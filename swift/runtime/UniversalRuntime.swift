// everyui — the UIKit support runtime for the Swift backend (tvOS and iOS).
//
// The render seam's primitives as plain Swift functions over `V`, one per `@native` facade in
// tvos/src/main/scala/everyui/tvos/facades.scala — the twin of roku/runtime/UniversalRuntime.brs. A node is a
// UIKit view: a `UILabel` for text, a `UIImageView` for an image, a plain `UIView` for a container. Layout is
// absolute: every view is placed by its own top-left `(x, y)` and size, kept in a side table so a rotation
// (a `transform`, which makes `frame` meaningless) never disturbs it.

import UIKit
import CoreText
import QuartzCore
import ImageIO
import CoreImage
import MediaAccessibility
import GameController
import Security
// A block between `// @needs <names>` and `// @end needs` is left out of an app whose program calls none of the
// names (AppleApp.assemble): an app with no location has no Core Location, and no purpose strings for it to give.
// @needs uiLocation uiVisits
import CoreLocation
// @end needs
// @needs uiFilePick uiFileRead
#if os(iOS)
import PhotosUI
import UniformTypeIdentifiers
#endif
// @end needs
#if os(iOS)
import WebKit   // WebView: there is no WebKit on tvOS, so a tvOS build neither references nor links it
#endif

// MARK: - app state

enum UI {
    /// The view every component of the window acting hangs off (Panes, WindowsRuntime.swift), 1920x1080 points on an
    /// Apple TV; and, of that window too, what its screen's edges take (the safe area), which the root is placed inside,
    /// what is told as it changes size, and the keys it was told are down.
    static var root: UIView! {
        get { Panes.acting.root }
        set { Panes.acting.root = newValue }
    }
    static var safe: UIEdgeInsets { Panes.acting.safe }
    /// `--freeze=<seconds>` from the launch arguments, or -1.
    static var freeze: Double = -1.0
    /// `--viewport=WxH`: lay out at that size whatever the screen (a phone shows the top-left of a TV frame).
    static var viewport: CGSize? = nil
    /// The animation callback, a Scala closure, driven by a display link.
    static var tick: V = .vNull
    /// The key hook, a Scala closure (uiOnKey).
    static var key: V = .vNull
    /// The program started, where a launch in the background shows it no screen to start with (main.swift).
    static var begin: (() -> Void)? = nil
    /// The path the app is to start at, where something of the system's opened it at one before the program asked, and
    /// who hears of one after that (uiOnOpenPath).
    static var openPath = ""
    static var opener: V = .vNull
    static var frames = 0
    static var collections = 0
    static var allocs = 0
    static var allocsAt = 0
    static var collectMs = 0.0
    static var collectMaxMs = 0.0
    static var reported = CACurrentMediaTime()
    static var fonts: [String: UIFontDescriptor] = [:]   // a face by its file in fonts/ (registerFonts)
    /// How tall an Apple TV's screen is in units, where the app says so (AppleApp.tvHeight's key in the Info.plist, or
    /// `--tv-height=<units>`): 540 lays it out as every other TV is. 0: in the screen's own points, 1080 of them.
    static var tvHeight: Double = {
        #if os(tvOS)
        return (Bundle.main.object(forInfoDictionaryKey: "EveryUITvHeight") as? String).flatMap { Double($0) } ?? 0
        #else
        return 0
        #endif
    }()
    /// Points to one of the units the app is laid out in, before any size it is drawn at (UiScale). A viewport asked for
    /// is laid out as it is.
    static let units: Double = tvHeight > 0 && viewport == nil ? Double(UIScreen.main.bounds.height) / tvHeight : 1.0
    /// Points of the screen to one of the app's units: `units` times the size the app is drawn at (uiSetRootScale).
    static var scale: Double = units
    /// The screen's own pixels to one of the app's units, which what is drawn of letters and shapes is made at.
    static var sharpness: CGFloat { UIScreen.main.scale * CGFloat(max(1.0, scale)) }
    /// Told as the system's light or dark changes.
    static var schemes: [V] = []
    /// What hears the text size change (uiOnTextScale), kept as long as the app runs.
    static var textScaleObservers: [NSObjectProtocol] = []
    /// Whether the Keychain has refused a secret (uiSecretPut), said once.
    static var secretsUnkept = false
    /// Each secret as it was read or kept this run (uiSecretGet), so the Keychain, asked through securityd, is asked once.
    static var secrets: [String: String] = [:]
    /// The text dialog up (uiEditText), and what closes it, Done (true) or Cancel, for the drive's keys and typing.
    static var editing: (UIAlertController, (Bool) -> Void)? = nil
    /// The drive's hook into the program (uiOnDrive), where the app was built and launched to be driven.
    static var drive: V = .vNull
    /// How near a finger is to a control it can reach (uiOnTapReach): the program's rule, or null before one is told.
    static var reach: V = .vNull
    /// The event being reported: its modifiers (ctrl, meta, alt, shift), whether a finger made it, its button.
    static var modifiers: (Bool, Bool, Bool, Bool) = (false, false, false, false)
    /// What Option makes of the key being reported (uiOptionOf), "" but for a letter or a digit held with it.
    static var option = ""
    static var finger = true
    static var button = 0
    /// The app's reading direction (uiSetDirection), which a label's start follows.
    static var rtl = false
    /// How many times it has changed: a label made or styled before the last is styled again (OutlinedLabel.turned).
    static var turns = 0
}

/// The program's closures the runtime holds itself, roots of the collector with what RtHeld holds.
func uiHooks() -> [V] {
    var all: [V] = [UI.tick, UI.key, UI.drive, UI.reach] + Panes.roots() + UI.schemes
    all.append(contentsOf: [Pictures.svg, Pictures.failed])
    all.append(contentsOf: [Pins.find, Pins.headers, Pins.renew])
    all.append(contentsOf: uiPictureRoots())
    all.append(contentsOf: uiPointerRoots())
    all.append(contentsOf: uiWebRoots())
    all.append(contentsOf: uiFieldRoots())
    all.append(contentsOf: uiRichRoots())
    all.append(contentsOf: uiMediaRoots())
    all.append(contentsOf: uiWordRoots())
    for box in SocketDelegate.shared.boxes.values { all.append(contentsOf: [box.onOpen, box.onText, box.onClose]) }
    return all
}

/// Every node's absolute geometry: its top-left, size and rotation in the parent's coordinates.
struct Geo { var x = 0.0, y = 0.0, w = 0.0, h = 0.0, rot = 0.0, scale = 1.0 }
var geoTable: [ObjectIdentifier: Geo] = [:]

func geo(_ v: UIView) -> Geo { geoTable[ObjectIdentifier(v)] ?? Geo() }

/// Apply the geometry: the view's bounds are its size, its centre sits at the middle of its box, and its
/// rotation is a transform about that centre — exactly the DOM's `rotate()` and SceneGraph's pivot.
func place(_ v: UIView, _ g: Geo) {
    geoTable[ObjectIdentifier(v)] = g
    // The root is the view controller's view: the screen owns its geometry (`ui.size` is set to the screen's
    // size, which must not resize the root to 1920x0 between the two writes).
    if Panes.rooted(v) != nil { return }
    // Words changed and not yet the label's own: placed with them, before they are drawn
    if let l = v as? OutlinedLabel, l.owes() { return }
    // Text that was never given a size takes its natural size, as a `div` or a SceneGraph `Label` does; text that wraps
    // at a width it was given is as tall as its lines there.
    var w = g.w, h = g.h
    if let l = v as? UILabel {
        // (a label of several lines that does not wrap is as wide as its longest, whatever it was given: UIKit wraps
        // any label of more than one line at its width, which code laid out as it is written must not be)
        if let o = l as? OutlinedLabel, !o.wraps, l.numberOfLines > 1 {
            w = max(w, Double(o.natural.width))
        }
        if w > 0 && h <= 0 && l.numberOfLines != 1 { h = labelHeight(l, w) }
        else if w <= 0 || h <= 0 {
            let natural = (l as? OutlinedLabel)?.natural ?? l.intrinsicContentSize
            if w <= 0 { w = Double(natural.width) }
            if h <= 0 { h = Double(natural.height) }
        }
    }
    v.bounds = CGRect(x: 0, y: 0, width: w, height: h)
    v.center = CGPoint(x: g.x + w / 2.0, y: g.y + h / 2.0)
    v.transform = CGAffineTransform(rotationAngle: g.rot).scaledBy(x: g.scale, y: g.scale)
    if let p = v as? PictureView { pictureResized(p) }
}

func view(_ v: V) -> UIView? {
    #if EVERYUI_DRIVE || DEBUG
    Baton.came(from: "a view")
    #endif
    if case .vRef(let o) = v { return (o as? RtView)?.view }
    return nil
}

/// A view as the program holds it. The last of the program's to let it go may be work put off, on the worker's thread
/// (WorkRuntime.swift), and a view is the main thread's to take down: there it is let go of by the main thread, on a turn
/// of its own. One is made with each view, and no other: the program knows a view from another by it.
final class RtView {
    private let held: Unmanaged<UIView>
    var view: UIView { held.takeUnretainedValue() }
    init(_ view: UIView) { held = Unmanaged.passRetained(view) }
    deinit {
        if Thread.isMainThread { held.release() } else {
            let held = self.held
            DispatchQueue.main.async { held.release() }
        }
    }
}
func rtView(_ view: UIView) -> V { .vRef(RtView(view)) }

func dbl(_ v: V) -> Double { rtD(v) ?? 0.0 }

func uiColor(_ hex: String) -> UIColor {
    var s = hex.hasPrefix("#") ? String(hex.dropFirst()) : hex
    if s.count == 3 { s = s.map { "\($0)\($0)" }.joined() }
    // #rrggbb, or #rrggbbaa
    let alpha: CGFloat = s.count == 8 ? CGFloat(UInt32(s.suffix(2), radix: 16) ?? 255) / 255.0 : 1.0
    if s.count == 8 { s = String(s.prefix(6)) }
    let n = UInt32(s, radix: 16) ?? 0
    return UIColor(red: CGFloat((n >> 16) & 0xFF) / 255.0, green: CGFloat((n >> 8) & 0xFF) / 255.0,
                   blue: CGFloat(n & 0xFF) / 255.0, alpha: alpha)
}

/// A site-absolute asset path (`/images/icon.png`) inside the app bundle, by its path alone: a query (`?v=3`) or a
/// fragment is a server's to read, as Android's assets have it.
func bundlePath(_ uri: String) -> String {
    let bare = String(uri.prefix { $0 != "?" && $0 != "#" })
    let rel = bare.hasPrefix("/") ? String(bare.dropFirst()) : bare
    return (Bundle.main.resourcePath ?? ".") + "/" + rel
}

/// Register the faces in the app's `fonts/` (EveryUI's, and an app's registered beside them with Faces.register) and
/// remember each by its file, which Faces chooses for a family and a CSS weight as on every other platform. Each was
/// once remembered as "Open Sans" at 400 or 600 by its name, so an app's Roboto-Light, -Regular, -Medium and -Bold
/// were all Open Sans 400, whichever the folder listed last drawing every weight of the app's words.
func registerFonts() {
    let dir = (Bundle.main.resourcePath ?? ".") + "/fonts"
    for name in ((try? FileManager.default.contentsOfDirectory(atPath: dir)) ?? []).sorted()
        where name.hasSuffix(".ttf") || name.hasSuffix(".otf") {
        let url = URL(fileURLWithPath: dir + "/" + name)
        CTFontManagerRegisterFontsForURL(url as CFURL, .process, nil)
        guard let descriptors = CTFontManagerCreateFontDescriptorsFromURL(url as CFURL) as? [UIFontDescriptor],
              let d = descriptors.first else { continue }
        UI.fonts[name] = d
        print("[ui] font \(name) → \(d.postscriptName)")
    }
}

/// How many lines `s` was written with: one, and one more for each line break.
func uiLineCount(_ s: String) -> Int { s.reduce(1) { $1 == "\n" || $1 == "\r\n" || $1 == "\r" ? $0 + 1 : $0 } }

/// The face in `file` (the app's `fonts/`), or the system's at a CSS weight where there is no such file.
func font(_ file: String, _ weight: Int, _ size: Double) -> UIFont {
    if let d = UI.fonts[file] { return UIFont(descriptor: d, size: size) }
    return UIFont.systemFont(ofSize: size, weight: systemWeight(weight))
}

/// A CSS weight as UIKit's: each hundred its own, as Android's Typeface.create takes it (400 regular, 500 medium,
/// 600 semibold, 700 bold), where 600 and above were all semibold and the rest regular.
func systemWeight(_ weight: Int) -> UIFont.Weight {
    switch weight {
    case ..<150: return .ultraLight
    case ..<250: return .thin
    case ..<350: return .light
    case ..<450: return .regular
    case ..<550: return .medium
    case ..<650: return .semibold
    case ..<750: return .bold
    case ..<850: return .heavy
    default: return .black
    }
}

// MARK: - nodes

private let rootHeld = rtView(UI.root)
func uiRoot() -> V { rootHeld }

func uiText() -> V {
    let l = OutlinedLabel()
    place(l, Geo())
    return rtView(l)
}

func uiGetText(_ node: V) -> V {
    if let s = fieldText(view(node)) { return .vStr(s) }
    return .vStr((view(node) as? UILabel)?.text ?? "")
}

/// The words, as many lines as they were written with (a line break in them is one, as Android's setText has it):
/// a label is otherwise one line, and showed the words up to the first break alone.
func uiSetText(_ node: V, _ text: V) -> V {
    if fieldSetText(view(node), rtS(text)) { return .vNull }
    guard let l = view(node) as? UILabel else { return .vNull }
    let s = rtS(text)
    let lines = (l as? OutlinedLabel)?.wraps == true ? 0 : uiLineCount(s)
    if l.numberOfLines != lines { l.numberOfLines = lines }
    l.text = s
    place(l, geo(l))
    return .vNull
}

/// How tall a label's words are laid out `width` wide, as it draws them: whole pixels, so its last line is never cut.
func labelHeight(_ l: UILabel, _ width: Double) -> Double {
    (l as? OutlinedLabel)?.settle()
    let room = CGRect(x: 0, y: 0, width: width, height: 100_000)
    let r = l.textRect(forBounds: room, limitedToNumberOfLines: l.numberOfLines)
    return Double(r.height.rounded(.up))
}

/// Whether a label wraps at its width, as many lines as it takes, or keeps the lines its words were written with.
func uiSetWraps(_ node: V, _ on: V) -> V {
    guard let l = view(node) as? OutlinedLabel else { return .vNull }
    let wraps = rtB(on)
    if wraps == l.wraps { return .vNull }
    l.wraps = wraps
    l.numberOfLines = wraps ? 0 : uiLineCount(l.text ?? "")
    place(l, geo(l))
    return .vNull
}

/// How tall a label's words are wrapped at `width`.
func uiTextHeight(_ node: V, _ width: V) -> V {
    guard let l = view(node) as? UILabel else { return .vDbl(0) }
    return .vDbl(labelHeight(l, dbl(width)))
}

/// Where a label's lines sit and which way its words run (OutlinedLabel.styled).
func uiSetTextAlign(_ node: V, _ align: V, _ direction: V) -> V {
    if fieldAlign(view(node), rtS(align), rtS(direction)) { return .vNull }
    guard let l = view(node) as? OutlinedLabel else { return .vNull }
    l.align = rtS(align)
    l.direction = rtS(direction)
    return .vNull
}

/// The app's reading direction: every label's start on its side, those running their own way (`auto`, `ltr`, `rtl`)
/// as before.
func uiSetDirection(_ rtl: V) -> V {
    UI.rtl = rtB(rtl)
    // (every label on the page now; one that is not is turned as it comes on it, OutlinedLabel.didMoveToWindow)
    UI.turns += 1
    var views: [UIView] = Panes.all.flatMap { [$0.root, $0.ground].compactMap { $0 } }
    while let v = views.popLast() {
        if let l = v as? OutlinedLabel { l.turned() } else { views.append(contentsOf: v.subviews) }
    }
    fieldsRestyle()
    return .vNull
}

/// Each wrapped line `px` below the last; 0, the face's own spacing.
func uiSetLineHeight(_ node: V, _ px: V) -> V {
    guard let l = view(node) as? OutlinedLabel else { return .vNull }
    l.advance = CGFloat(max(0, dbl(px)))
    place(l, geo(l))
    return .vNull
}

/// A shadow behind a label's letters, `blur` its spread as CSS has it, or none for "": the layer's own, which follows
/// the glyphs it draws.
func uiSetTextShadow(_ node: V, _ x: V, _ y: V, _ blur: V, _ hex: V) -> V {
    guard let l = view(node) as? UILabel else { return .vNull }
    let s = rtS(hex)
    if s.isEmpty { l.layer.shadowOpacity = 0; return .vNull }
    let colour = uiColor(s)
    var alpha: CGFloat = 1
    colour.getRed(nil, green: nil, blue: nil, alpha: &alpha)
    l.layer.shadowColor = colour.withAlphaComponent(1).cgColor
    l.layer.shadowOpacity = Float(alpha)
    l.layer.shadowOffset = CGSize(width: dbl(x), height: dbl(y))
    l.layer.shadowRadius = CGFloat(dbl(blur) / 2.0)
    l.layer.masksToBounds = false
    return .vNull
}

/// Whether the app bundle holds a file at `path` (a query or a fragment left off).
func uiBundled(_ path: V) -> V { .vBool(FileManager.default.fileExists(atPath: bundlePath(rtS(path)))) }

/// Whether words shown with `direction` ("", "auto", "ltr", "rtl") run right to left, the app's own direction being
/// UI.rtl: "auto" by the first letter with a direction (uiFirstStrong), or the app's where there is none.
func uiRightToLeft(_ direction: String, _ words: String) -> Bool {
    switch direction {
    case "rtl": return true
    case "ltr": return false
    case "auto": return uiFirstStrong(words) ?? UI.rtl
    default: return UI.rtl
    }
}

/// Whether the first letter of `words` with a direction reads right to left; nil where none has one:
/// everyui.text.Bidi's rule, over the same UTF-16 units.
func uiFirstStrong(_ words: String) -> Bool? {
    for u in words.utf16 {
        let c = Int(u)
        if (c >= 0x41 && c <= 0x5A) || (c >= 0x61 && c <= 0x7A) { return false }
        if c < 0xAA { continue }
        if c < 0x590 {
            if c == 0xAA || c == 0xB5 || c == 0xBA || (c >= 0xC0 && c <= 0x2B8 && c != 0xD7 && c != 0xF7) ||
                (c >= 0x2BB && c <= 0x2C1) || c == 0x2D0 || c == 0x2D1 || (c >= 0x2E0 && c <= 0x2E4) || c == 0x2EE ||
                (c >= 0x370 && c != 0x374 && c != 0x375 && c != 0x37E && c != 0x384 && c != 0x385 && c != 0x387) {
                return false
            }
            continue
        }
        if c < 0x900 {
            // Hebrew's points, Arabic's marks and digits, have none
            if (c >= 0x591 && c <= 0x5C7) || (c >= 0x600 && c <= 0x61A && c != 0x608 && c != 0x60B && c != 0x60D) ||
                (c >= 0x64B && c <= 0x66C) || c == 0x670 || (c >= 0x6D6 && c <= 0x6ED && c != 0x6E5 && c != 0x6E6) ||
                (c >= 0x6F0 && c <= 0x6F9) || (c >= 0x816 && c <= 0x82D && c != 0x81A && c != 0x824 && c != 0x828) ||
                (c >= 0x8D3 && c <= 0x8FF) { continue }
            return true
        }
        if c < 0x2000 { return false }
        if c == 0x200E { return false }
        if c == 0x200F { return true }
        if c < 0x2C00 { continue }
        if c < 0xD800 {
            if (c >= 0x2E00 && c <= 0x2E7F) || (c >= 0x3000 && c <= 0x303F) { continue }
            return false
        }
        if c == 0xD802 || c == 0xD803 || c == 0xD83A || c == 0xD83B { return true }
        if c < 0xF900 { continue }
        if c < 0xFB1D { return false }
        if c < 0xFE00 {
            if (c >= 0xFD3E && c <= 0xFD4F) || c == 0xFDFD { continue }
            return true
        }
        if c >= 0xFE70 && c <= 0xFEFE { return true }
        if (c >= 0xFF21 && c <= 0xFF3A) || (c >= 0xFF41 && c <= 0xFF5A) || (c >= 0xFF66 && c <= 0xFFDC) { return false }
    }
    return nil
}

func uiGetX(_ node: V) -> V { guard let v = view(node) else { return .vDbl(0) }; return .vDbl(geo(v).x) }
func uiSetX(_ node: V, _ x: V) -> V {
    guard let v = view(node) else { return .vNull }
    var g = geo(v); g.x = dbl(x); place(v, g)
    return .vNull
}
func uiGetY(_ node: V) -> V { guard let v = view(node) else { return .vDbl(0) }; return .vDbl(geo(v).y) }
func uiSetY(_ node: V, _ y: V) -> V {
    guard let v = view(node) else { return .vNull }
    var g = geo(v); g.y = dbl(y); place(v, g)
    return .vNull
}
func uiSetTranslation(_ node: V, _ x: V, _ y: V) -> V {
    guard let v = view(node) else { return .vNull }
    var g = geo(v); g.x = dbl(x); g.y = dbl(y); place(v, g)
    return .vNull
}

/// Radians, clockwise, about the node's own centre (UIKit's y axis points down, so a positive angle is
/// clockwise, as CSS's is).
func uiGetRotation(_ node: V) -> V { guard let v = view(node) else { return .vDbl(0) }; return .vDbl(geo(v).rot) }
func uiSetRotation(_ node: V, _ radians: V) -> V {
    guard let v = view(node) else { return .vNull }
    var g = geo(v); g.rot = dbl(radians); place(v, g)
    return .vNull
}

/// Drawn larger or smaller about its own centre, which is where the transform is applied.
func uiSetScale(_ node: V, _ factor: V) -> V {
    guard let v = view(node) else { return .vNull }
    var g = geo(v); g.scale = dbl(factor); place(v, g)
    return .vNull
}

/// The whole app drawn `factor` times its size (everyui.theme.UiScale), over the units an Apple TV is laid out in
/// (UI.units), in every window of it: each root's sublayers scaled from its top left.
/// A sublayer transform applies about the layer's anchor (its centre), so the scale is moved back to the corner.
func uiSetRootScale(_ factor: V) -> V {
    let before = UI.scale
    if UI.root == nil { return .vNull }
    UI.scale = dbl(factor) * UI.units
    for pane in Panes.all { scaleRoot(pane, UI.scale != before) }
    return .vNull
}

private func scaleRoot(_ pane: Pane, _ again: Bool) {
    guard let root = pane.root else { return }
    let f = CGFloat(UI.scale)
    if again { redrawn(root) }
    let cx = root.bounds.width * root.layer.anchorPoint.x, cy = root.bounds.height * root.layer.anchorPoint.y
    let drawn = CATransform3DConcat(CATransform3DMakeScale(f, f, 1),
        CATransform3DMakeTranslation((f - 1) * cx, (f - 1) * cy, 0))
    root.layer.sublayerTransform = drawn
    pane.ground?.layer.sublayerTransform = drawn
    lookIf(root)?.changed()
}

/// What draws letters or a film in pixels of its own making under `v`, to be made again at the size now drawn at.
private func redrawn(_ v: UIView) {
    if v is OutlinedLabel || v is MediaView { v.setNeedsLayout() }
    for inner in v.subviews { redrawn(inner) }
}

/// `v` placed in `frame` of its parent with as many points of its own as the screen has there, where the app is drawn
/// larger: for a player's view, which makes its picture of as many pixels as its view has points.
func placeSharp(_ v: UIView, _ frame: CGRect) {
    let f = CGFloat(max(1.0, UI.scale))
    if f == 1 && v.transform.isIdentity {
        v.frame = frame
        return
    }
    v.bounds = CGRect(x: 0, y: 0, width: frame.width * f, height: frame.height * f)
    v.center = CGPoint(x: frame.midX, y: frame.midY)
    v.transform = CGAffineTransform(scaleX: 1 / f, y: 1 / f)
}

func uiSetFontSize(_ node: V, _ size: V) -> V {
    if fieldFont(view(node), { $0.withSize(dbl(size)) }) { return .vNull }
    if let l = view(node) as? UILabel { l.font = l.font.withSize(dbl(size)); place(l, geo(l)) }
    return .vNull
}

/// `"#rrggbb"` onto a label's text colour.
func uiSetColor(_ node: V, _ hex: V) -> V {
    if fieldColor(view(node), uiColor(rtS(hex))) { return .vNull }
    (view(node) as? UILabel)?.textColor = uiColor(rtS(hex))
    return .vNull
}

/// An edge `width` points each side round a label's letters in `hex`, or none for "".
func uiSetTextOutline(_ node: V, _ width: V, _ hex: V) -> V {
    guard let l = view(node) as? OutlinedLabel else { return .vNull }
    let colour = rtS(hex)
    l.edgeWidth = colour.isEmpty ? 0 : CGFloat(dbl(width))
    l.edgeColor = colour.isEmpty ? .clear : uiColor(colour)
    l.setNeedsDisplay()
    return .vNull
}

/// A face by its file in the app's `fonts/` (Faces' choice for a family and weight), or the system's at a CSS weight
/// for ""; size in points, the label's own for 0.
func uiSetFont(_ node: V, _ file: V, _ weight: V, _ size: V) -> V {
    if fieldFont(view(node), { font(rtS(file), Int(dbl(weight)), dbl(size) > 0 ? dbl(size) : Double($0.pointSize)) }) {
        return .vNull
    }
    guard let l = view(node) as? UILabel else { return .vNull }
    let f = font(rtS(file), Int(dbl(weight)), dbl(size) > 0 ? dbl(size) : Double(l.font.pointSize))
    l.font = (l as? OutlinedLabel)?.axed(f) ?? f
    place(l, geo(l))
    return .vNull
}

/// Extra space after each letter of a label, in points (0 for the face's own): UIKit's kern.
func uiSetLetterSpacing(_ node: V, _ px: V) -> V {
    if fieldKern(view(node), dbl(px)) { return .vNull }
    guard let l = view(node) as? OutlinedLabel else { return .vNull }
    l.kern = CGFloat(dbl(px))
    place(l, geo(l))
    return .vNull
}

/// A label's face made italic: the face's own italic where UIKit finds one, else its upright letters slanted (a
/// shear, as a browser slants a face that has no italic). Upright again is the face set afresh (`uiSetFont`).
func uiSetItalic(_ node: V) -> V {
    if fieldFont(view(node), italicOf) { return .vNull }
    guard let l = view(node) as? UILabel else { return .vNull }
    l.font = italicOf(l.font)
    place(l, geo(l))
    return .vNull
}

/// A face's italic: its own where UIKit finds one, else its upright letters slanted.
func italicOf(_ f: UIFont) -> UIFont {
    let d = f.fontDescriptor
    if let italic = d.withSymbolicTraits(d.symbolicTraits.union(.traitItalic)) {
        return UIFont(descriptor: italic, size: f.pointSize)
    }
    return UIFont(descriptor: d.withMatrix(CGAffineTransform(a: 1, b: 0, c: 0.2, d: 1, tx: 0, ty: 0)), size: f.pointSize)
}

/// How wide `words` are on one line in `face`, unrounded; nil where another face draws some of them, or a line breaks.
func lineWidth(_ words: String, _ face: UIFont) -> CGFloat? {
    if words.utf8.contains(10) || words.utf8.contains(13) { return nil }
    let line = CTLineCreateWithAttributedString(NSAttributedString(string: words, attributes: [.font: face]))
    for run in (CTLineGetGlyphRuns(line) as? [CTRun]) ?? [] {
        guard let drawn = (CTRunGetAttributes(run) as NSDictionary)[kCTFontAttributeName] as? UIFont,
              drawn.fontName == face.fontName else { return nil }
    }
    return CGFloat(CTLineGetTypographicBounds(line, nil, nil, nil))
}

/// A label's text width at exactly `size` points of its face: the advance width, as a browser measures it, its
/// letter spacing with it.
func uiTextWidth(_ node: V, _ uri: V, _ size: V) -> V {
    if let w = fieldWidth(view(node), dbl(size)) { return .vDbl(w) }
    guard let l = view(node) as? UILabel else { return .vDbl(0) }
    if let w = (l as? OutlinedLabel)?.styledWidth() { return .vDbl(w) }
    let points = CGFloat(dbl(size))
    let f: UIFont = l.font.pointSize == points ? l.font : l.font.withSize(points)
    let kern = (l as? OutlinedLabel)?.kern ?? 0
    if kern == 0, let words = l.text, let w = lineWidth(words, f) { return .vDbl(Double(w)) }
    // (a spacing of none is left out: UIKit takes one of 0 for letters not to be kerned, which the label's are)
    let w = ((l.text ?? "") as NSString).size(withAttributes: kern == 0 ? [.font: f] : [.font: f, .kern: kern]).width
    return .vDbl(Double(w))
}

/// The laid-out size: what was set, or for text its natural size.
func uiGetWidth(_ node: V) -> V {
    guard let v = view(node) else { return .vDbl(0) }
    let g = geo(v)
    if g.w > 0 { return .vDbl(g.w) }
    if let l = v as? OutlinedLabel { return .vDbl(Double(l.natural.width)) }
    return .vDbl(0)
}
func uiGetHeight(_ node: V) -> V {
    guard let v = view(node) else { return .vDbl(0) }
    let g = geo(v)
    if g.h > 0 { return .vDbl(g.h) }
    if let l = v as? OutlinedLabel { return .vDbl(Double(l.natural.height)) }
    return .vDbl(0)
}

/// A container's view. Made an element of its own to VoiceOver with no label given (a Button, named by its words),
/// it is named by the words drawn in it as they are now (a label bound to change), as the web names a button by its
/// content; with VoiceOver off nothing else named it, so XCTest found no "Stop typing" button. A field of the
/// platform's own inside it (NaboTV's DeviceField: a bare field in a box the focus stops on, a button) keeps it from
/// being an element, which would hide the field from VoiceOver and from XCTest.
final class NodeView: UIView, Looked {
    /// How its box looks (LooksRuntime.swift), and whether what it holds is cut to it (uiSetClip).
    var look: Look? = nil
    var clips = false
    /// Where what it holds goes: itself, or a view inside it where its shadow or its ring is drawn outside its box.
    var holder: UIView { look?.inner ?? self }
    /// What it draws, where it is a drawing (uiFigure).
    var figures: Figures? = nil
    override func layoutSubviews() {
        super.layoutSubviews()
        look?.apply()
    }

    override var accessibilityLabel: String? {
        get {
            if let given = super.accessibilityLabel { return given }
            guard super.isAccessibilityElement else { return nil }
            var words: [String] = []
            wordsWithin(self, &words)
            // (else those of what labels it beside it)
            return words.isEmpty ? labelledWords(self) : words.joined(separator: " ")
        }
        set { super.accessibilityLabel = newValue }
    }

    /// Its description, and the words of what describes it on the screen as they are now (uiSetDescribedBy).
    override var accessibilityHint: String? {
        get { describedHint(self, super.accessibilityHint) }
        set { super.accessibilityHint = newValue }
    }

    #if os(iOS)
    override func accessibilityScroll(_ direction: UIAccessibilityScrollDirection) -> Bool {
        readerScroll(self, direction) || super.accessibilityScroll(direction)
    }
    #endif

    override var isAccessibilityElement: Bool {
        get { super.isAccessibilityElement && !fieldWithin(self) }
        set { super.isAccessibilityElement = newValue }
    }

    #if os(iOS)
    /// The links in its words, where it is an element, which hides what is in it from VoiceOver (a list's row): each an
    /// action of its own, by the link's words.
    override var accessibilityCustomActions: [UIAccessibilityCustomAction]? {
        get {
            let own = super.accessibilityCustomActions
            guard super.isAccessibilityElement else { return own }
            let links = wordActions(self)
            return links.isEmpty ? own : (own ?? []) + links
        }
        set { super.accessibilityCustomActions = newValue }
    }
    #endif
}

/// The words of the labels drawn under `v`, and of its pictures that have any, in order, an icon's glyph (the private use
/// area) left out.
func wordsWithin(_ v: UIView, _ words: inout [String]) {
    for s in v.subviews where !s.isHidden && s.alpha > 0 && !s.accessibilityElementsHidden {
        if let l = s as? UILabel {
            let t = (l.text ?? "").trimmingCharacters(in: .whitespacesAndNewlines)
            let shown = t.unicodeScalars.contains { c in
                !(0xE000...0xF8FF).contains(c.value) && c.value < 0xF0000
            }
            if shown { words.append(t) }
        } else if let p = s as? PictureView {
            // a picture's words for what it shows (ImageView.alt)
            if let said = p.accessibilityLabel, !said.isEmpty { words.append(said) }
        } else {
            wordsWithin(s, &words)
        }
    }
}

/// Whether a field of the platform's own (FieldBox) is under `v`.
func fieldWithin(_ v: UIView) -> Bool {
    v.subviews.contains { s in fieldEditor(s) != nil || fieldWithin(s) }
}

/// A container: a plain view (NodeView) that does not clip, so children animate past its edges as in the DOM.
func uiContainer() -> V {
    let v = NodeView()
    v.clipsToBounds = false
    place(v, Geo())
    return rtView(v)
}

func uiSetWidth(_ node: V, _ width: V) -> V {
    guard let v = view(node) else { return .vNull }
    var g = geo(v); g.w = dbl(width); place(v, g)
    return .vNull
}
func uiSetHeight(_ node: V, _ height: V) -> V {
    guard let v = view(node) else { return .vNull }
    var g = geo(v); g.h = dbl(height); place(v, g)
    return .vNull
}

/// `"#rrggbb"`, or `""` for transparent. The root's is the ground round it too, under the status bar and the home
/// indicator (outside the safe area), and the status bar's words are dark or light against it.
func uiSetBackgroundColor(_ node: V, _ hex: V) -> V {
    let s = rtS(hex)
    let colour: UIColor = s.isEmpty ? .clear : uiColor(s)
    if let v = view(node), let pane = Panes.rooted(v), UI.viewport == nil, v.superview != nil {
        (pane.ground ?? v).backgroundColor = colour
        pane.colour = s.isEmpty ? .white : colour
        EdgeGround.paint(pane)
    } else if let l = view(node) as? OutlinedLabel {
        // (the ground a UILabel draws for itself takes no corners unless its words are cut to them too)
        l.layer.backgroundColor = colour.cgColor
    } else if let v = view(node) {
        v.backgroundColor = colour
        // drawn again over its shadows, where it has any
        lookIf(v)?.changed()
    }
    return .vNull
}

/// What is behind the app's screens on an iPhone or an iPad and may be drawn past the safe area the root is placed in
/// (ScreenManager's picture and washes, uiSetPastScreen). UIKit clips all a view holds or none of it, and the root clips
/// the screens to itself, so these are in a view of their own under the root, placed and scaled as it is, with the
/// root's ground moved to it and the root clear over it. It is clipped as the root is, and all looks as it would in the
/// root, unless something in it is to be drawn past, with no dialog's sheet over the screen (`edges`).
///
/// Each window has its own (Pane): the view (`ground`), the nodes that belong in it (`marked`) and those of them drawn past
/// the root's edges now (`past`), the root's own colour (`colour`), and what a dialog's sheet makes of the screen (`edges`,
/// uiSetEdges), "" with none up.
enum EdgeGround {
    /// Under the root, made the first time something belongs in it.
    static func made(_ pane: Pane, _ root: UIView, _ around: UIView) -> UIView {
        if let v = pane.ground { return v }
        let v = UIView(frame: root.frame)
        v.clipsToBounds = true
        v.backgroundColor = root.backgroundColor
        v.layer.sublayerTransform = root.layer.sublayerTransform
        root.backgroundColor = .clear
        around.insertSubview(v, belowSubview: root)
        pane.ground = v
        // (and its gradient with its ground)
        lookIf(root)?.changed()
        return v
    }

    /// The window round the root painted, and what lies under the root let past it or not. The status bar's words follow
    /// the colour (RootViewController.preferredStatusBarStyle).
    static func paint(_ pane: Pane) {
        guard let around = pane.root?.superview else { return }
        let showing = pane.past.count > 0 && pane.past.allObjects.contains { $0.superview != nil }
        pane.ground?.clipsToBounds = !showing || !pane.edges.isEmpty
        around.backgroundColor = showing && !pane.edges.isEmpty ? uiColor(pane.edges) : pane.colour
        #if os(iOS)
        around.window?.rootViewController?.setNeedsStatusBarAppearanceUpdate()
        #endif
    }
}

/// Whether a node behind the screens is drawn past the root's edges, to the window's. Said of it before it is put in the
/// root, so it goes under it instead (uiAppend); nothing where the viewport is pinned, or on an Apple TV.
func uiSetPastScreen(_ node: V, _ on: V) -> V {
    #if os(iOS)
    guard UI.viewport == nil, let v = view(node) else { return .vNull }
    let pane = Panes.of(v)
    guard let root = pane.root, let around = root.superview else { return .vNull }
    let ground = EdgeGround.made(pane, root, around)
    pane.marked.add(v)
    if v.superview === root { ground.addSubview(v) }
    if rtB(on) { pane.past.add(v) } else { pane.past.remove(v) }
    EdgeGround.paint(pane)
    #endif
    return .vNull
}

/// The window round the root in `hex` while a dialog's sheet covers the screen, "" for its own (Platform.setEdges).
func uiSetEdges(_ hex: V) -> V {
    let pane = Panes.acting
    pane.edges = rtS(hex)
    if pane.ground != nil { EdgeGround.paint(pane) }
    return .vNull
}

func uiRemove(_ node: V) -> V {
    guard let v = view(node) else { return .vNull }
    let pane = Panes.of(v)
    let under = pane.ground != nil && v.superview === pane.ground
    v.removeFromSuperview()
    if under { EdgeGround.paint(pane) }
    return .vNull
}

/// An ARB file's messages as a map of Strings (Platform.parseMessages), parsed by JSONSerialization with its metadata
/// (`@key`, `@@locale`) and anything that is not a string left out, as a Roku's uiArbMessages parses them natively:
/// the Scala parser over the emitted String's characters took an app's table of thousands of words minutes, its first
/// screen with it. Text that is not a JSON object throws, as the parser does.
func uiArbMessages(_ text: V) throws -> V {
    if rtS(text).isEmpty { return _mapEmpty() }   // no file, no words, as on a Roku
    guard let any = try? JSONSerialization.jsonObject(with: Data(rtS(text).utf8)),
          let json = any as? [String: Any] else {
        return try RtThrow(rtException("RuntimeException", "not an ARB file: " + String(rtS(text).prefix(80))))
    }
    var pairs: [V] = []
    pairs.reserveCapacity(json.count)
    for (k, v) in json where !k.hasPrefix("@") { if let s = v as? String { pairs.append(Tuple2(.vStr(k), .vStr(s))) } }
    return _mapFromPairs(rtArr(pairs))
}

/// A text file as UTF-8, then `done(text)` on the main queue (Platform.readText): one in the bundle by its path (a
/// leading `/` is the bundle's root, as Android reads its assets and a Roku `pkg:/`), a `file:` URL, or one at an
/// http(s) URL (an SVG icon), read off the main thread either way. One that is not there, or will not read, is logged
/// and answered with "", as on Android and a Roku, where the shared API has nothing else to say it with.
func uiReadTextThen(_ path: V, _ done: V) -> V {
    let p = rtS(path)
    let held = RtHeld.hold(done)
    func answer(_ text: String?, _ why: String) {
        DispatchQueue.main.async {
            RtHeld.release(held)
            if text == nil { print("[ui] readText: " + why) }
            RtGuard("a file read", done, [.vStr(text ?? "")])
        }
    }
    if p.hasPrefix("http://") || p.hasPrefix("https://"), let u = URL(string: p) {
        var request = URLRequest(url: u)
        request.timeoutInterval = 30
        // (without its address, whose query is the app's)
        let pinned = Pins.file(p, request, "") { outcome in
            switch outcome {
            case .answered(let r, let data):
                if r.statusCode >= 200 && r.statusCode < 300 { answer(String(decoding: data, as: UTF8.self), "") }
                else { answer(nil, "a file on a pinned origin: HTTP " + String(r.statusCode)) }
            case .refused(let why): answer(nil, "a file on a pinned origin: " + why.words)
            case .failed(let why): answer(nil, "a file on a pinned origin: " + why)
            }
        }
        if pinned != nil { return .vNull }
        URLSession.shared.dataTask(with: request) { data, response, error in
            let status = (response as? HTTPURLResponse)?.statusCode ?? 0
            if let error = error { answer(nil, p + ": " + error.localizedDescription) }
            else if status < 200 || status >= 300 { answer(nil, p + ": HTTP " + String(status)) }
            else { answer(String(decoding: data ?? Data(), as: UTF8.self), "") }
        }.resume()
        return .vNull
    }
    let file = p.hasPrefix("file:") ? (URL(string: p)?.path ?? "") : bundlePath(p)
    DispatchQueue.global(qos: .userInitiated).async {
        if let data = FileManager.default.contents(atPath: file) { answer(String(decoding: data, as: UTF8.self), "") }
        else {
            answer(nil, (FileManager.default.fileExists(atPath: file) ? "could not read " : "no such file ") + file)
        }
    }
    return .vNull
}

// MARK: - pictures: an image node, and what loads and decodes its pictures

/// An image node: a UIImageView that knows the picture it was last asked for, so one that comes after it was asked for
/// another is never shown, and what it is drawn with (a tint, a blur), over the picture as it was decoded.
final class PictureView: UIImageView, Looked {
    /// How its box looks (LooksRuntime.swift), and the view its picture is drawn in where that is not itself: over its
    /// edge, and cut to its corners while its shadow is not.
    var look: Look? = nil
    private(set) var face: UIImageView? = nil
    override var image: UIImage? {
        get {
            if let f = face { return f.image }
            return super.image
        }
        set {
            if let f = face { f.image = newValue } else { super.image = newValue }
            // (darkened by its own shape)
            if let l = look, l.darkened > 0 { l.changed() }
        }
    }
    /// Its picture moved into a view of its own (Look.apply).
    func hold() {
        let made = UIImageView(image: super.image)
        made.contentMode = contentMode
        made.layer.magnificationFilter = layer.magnificationFilter
        super.image = nil
        addSubview(made)
        face = made
    }
    override func layoutSubviews() {
        super.layoutSubviews()
        look?.apply()
    }
    /// The address asked for last, and a ticket that changes with it: what comes for an older ticket is let go.
    var uri = ""
    var ticket = 0
    /// What it waits on (Pictures.want), to give up as it is asked for another or for none.
    var waiter = 0
    /// The picture as decoded, before its tint and blur.
    var decoded: Picture? = nil
    /// Asked again at a larger size, for this ticket, once: a picture decoded smaller than it came to be drawn.
    var askedAgain = false
    var tint: UIColor? = nil
    var blur = 0.0
    /// What the blur under way, or the blurred picture shown, was made of.
    var blurredFor = ""
    /// A look at its size is waiting for the turn to end (place, as it is resized).
    var looking = false
    /// Told whether the picture asked for last is drawn (uiHearImage): the program's, a root of the collector while the
    /// view lives (uiPictureRoots).
    var told: V = .vNull
    /// The views something listens to.
    static let heard = NSHashTable<PictureView>.weakObjects()
    /// (drawn, false) told, where something listens: the picture before it goes as another is asked for.
    func tell(_ drawn: Bool) {
        if rtIsFn(told) { RtGuardIn(self, "a picture drawn", told, [.vBool(drawn), .vBool(false)]) }
    }
    /// Whether its picture is to move (uiSetImagePlaying), and what moves it, where it has more than one frame.
    var playing = false
    var motion: PictureMotion? = nil
    /// Told whether the picture it has moves (uiHearImageMoves), and what it was told last.
    var toldMoves: V = .vNull
    var saidMoves = false
    func tellMoves() {
        let moves = motion != nil
        if moves == saidMoves { return }
        saidMoves = moves
        if rtIsFn(toldMoves) { RtGuardIn(self, "a picture that moves", toldMoves, [.vBool(moves)]) }
    }
    /// Whether its picture moves now: told to, in a window, and its loops not all played.
    var moving: Bool {
        guard let m = motion else { return false }
        return playing && window != nil && !m.ended
    }
    /// On the clock while its picture moves, off it while it does not.
    func settle() {
        if moving { PictureClock.shared.add(self) } else if motion != nil { PictureClock.shared.remove(self) }
    }
    override func didMoveToWindow() {
        super.didMoveToWindow()
        settle()
    }
    override var accessibilityHint: String? {
        get { describedHint(self, super.accessibilityHint) }
        set { super.accessibilityHint = newValue }
    }
}

func uiPictureRoots() -> [V] { PictureView.heard.allObjects.flatMap { [$0.told, $0.toldMoves] } }

/// `f(drawn, false)` as the picture the view was given last comes (true) or fails (false); and nobody told any more.
func uiHearImage(_ node: V, _ f: V) -> V {
    guard let iv = view(node) as? PictureView else { return .vNull }
    iv.told = f
    PictureView.heard.add(iv)
    return .vNull
}
func uiUnhearImage(_ node: V) -> V {
    guard let iv = view(node) as? PictureView else { return .vNull }
    iv.told = .vNull
    if !rtIsFn(iv.toldMoves) { PictureView.heard.remove(iv) }
    return .vNull
}

/// `f(moves)` as the picture the view has is known to have more than one frame to play, and false as another takes its
/// place; told at once what is known.
func uiHearImageMoves(_ node: V, _ f: V) -> V {
    guard let iv = view(node) as? PictureView else { return .vNull }
    iv.toldMoves = f
    PictureView.heard.add(iv)
    iv.saidMoves = iv.motion != nil
    RtGuard("a picture that moves", f, [.vBool(iv.saidMoves)])
    return .vNull
}

/// Whether the view's picture moves, where it has more than one frame: stopped, it stays at the frame it has come to,
/// and goes on from there.
func uiSetImagePlaying(_ node: V, _ on: V) -> V {
    guard let iv = view(node) as? PictureView else { return .vNull }
    iv.playing = rtB(on)
    iv.settle()
    return .vNull
}

/// Whether the view's picture is smoothed as it is drawn larger than it is, or each of its pixels a square.
func uiSetImageSmooth(_ node: V, _ on: V) -> V {
    let filter: CALayerContentsFilter = rtB(on) ? .linear : .nearest
    view(node)?.layer.magnificationFilter = filter
    (view(node) as? PictureView)?.face?.layer.magnificationFilter = filter
    return .vNull
}

/// A picture decoded: its image (none where only its size was read), its natural size in pixels, the longer side in
/// pixels it was decoded at, whether that is the most it is ever decoded at (its whole size, or Pictures.largest),
/// an SVG's text, to draw it again larger, and the frames of one that moves, whose image is its first.
final class Picture {
    let image: UIImage?
    let width: Double
    let height: Double
    let side: Double
    let whole: Bool
    let svg: String?
    let frames: PictureFrames?
    /// Whether it is an SVG with pictures written into it, which are decoded off the main thread before it is drawn.
    let written: Bool
    init(_ image: UIImage?, _ width: Double, _ height: Double, _ side: Double, _ whole: Bool, _ svg: String?,
         _ frames: PictureFrames? = nil, written: Bool = false) {
        self.image = image; self.width = width; self.height = height; self.side = side; self.whole = whole
        self.svg = svg; self.frames = frames; self.written = written
    }
}

/// A file of more than one frame to play (a GIF, an animated PNG or WebP): its bytes, how many frames it has, how many
/// times it plays (0: without end), how long its first frame stays, and the most pixels a frame is decoded at on its
/// longer side. None for the several images of an icon, a TIFF or an HEIF, which are not frames.
final class PictureFrames {
    let data: Data
    let count: Int
    let loops: Int
    let first: Double
    let most: Double
    /// Where ImageIO keeps the format's delays and loop count: its dictionary, and their names in it.
    private typealias Keys = (all: CFString, unclamped: CFString, delay: CFString, loops: CFString)
    private let keys: Keys

    init?(_ data: Data, _ source: CGImageSource, _ most: Double) {
        let count = CGImageSourceGetCount(source)
        guard count > 1, let type = CGImageSourceGetType(source) as String?,
              let keys = PictureFrames.named(type) else { return nil }
        self.data = data
        self.count = count
        self.most = most
        self.keys = keys
        // (a file that says no count plays once, as in a browser)
        let props = CGImageSourceCopyProperties(source, nil) as? [CFString: Any]
        let own = props?[keys.all] as? [CFString: Any]
        loops = max(0, (own?[keys.loops] as? NSNumber)?.intValue ?? 1)
        first = PictureFrames.delay(source, 0, keys)
    }

    private static func named(_ type: String) -> Keys? {
        if type == "com.compuserve.gif" {
            return (kCGImagePropertyGIFDictionary, kCGImagePropertyGIFUnclampedDelayTime,
                    kCGImagePropertyGIFDelayTime, kCGImagePropertyGIFLoopCount)
        }
        if type == "public.png" {
            return (kCGImagePropertyPNGDictionary, kCGImagePropertyAPNGUnclampedDelayTime,
                    kCGImagePropertyAPNGDelayTime, kCGImagePropertyAPNGLoopCount)
        }
        if #available(iOS 14.0, tvOS 14.0, *), type == "org.webmproject.webp" {
            return (kCGImagePropertyWebPDictionary, kCGImagePropertyWebPUnclampedDelayTime,
                    kCGImagePropertyWebPDelayTime, kCGImagePropertyWebPLoopCount)
        }
        return nil
    }

    /// How long frame `at` stays, in seconds: as the file says, or a tenth where that is under 20 ms, as in a browser.
    private static func delay(_ source: CGImageSource, _ at: Int, _ keys: Keys) -> Double {
        let props = CGImageSourceCopyPropertiesAtIndex(source, at, nil) as? [CFString: Any]
        let own = props?[keys.all] as? [CFString: Any]
        let said = (own?[keys.unclamped] as? NSNumber)?.doubleValue ?? (own?[keys.delay] as? NSNumber)?.doubleValue ?? 0
        return said < 0.0195 ? 0.1 : said
    }
    func delay(_ source: CGImageSource, _ at: Int) -> Double { PictureFrames.delay(source, at, keys) }
}

/// One frame decoded, blurred where the view is: none where it could not be read (the one before it stays). With it
/// what it was made for: the longer side asked for, in pixels, and the blur.
struct PictureFrame {
    let at: Int
    let image: UIImage?
    let delay: Double
    let side: Double
    let blur: Double
}

/// A view's picture as it moves: the frame shown and the one after it, decoded ahead off the main thread no larger than
/// the view draws it, and never more. Used on the main thread, but for `source`, which is its queue's.
final class PictureMotion {
    let file: PictureFrames
    /// The frame it has come to, and it decoded (none until the first is left: that is the still picture).
    private var at = 0
    private(set) var shown: PictureFrame? = nil
    private var next: PictureFrame? = nil
    private var decoding = false
    /// The frame shown is being decoded again (`fit`), and is to be once more after that.
    private var again = false
    private var stale = false
    private var delay: Double
    /// When the next frame is due, by the display's clock; 0 counts from the next tick.
    private var due = 0.0
    private var played = 0
    /// Its loops are all played: it rests at its last frame.
    private(set) var ended = false
    private var source: CGImageSource? = nil
    private lazy var queue = DispatchQueue(label: "everyui-picture-frames", qos: .userInitiated,
                                           autoreleaseFrequency: .workItem)

    init(_ file: PictureFrames) {
        self.file = file
        delay = file.first
    }

    /// Set going (again): the frame shown has its whole time from now.
    func start() { due = 0 }

    /// The display's tick: the next frame shown once it is due and decoded, and the one after it asked for.
    func tick(_ iv: PictureView, _ now: Double) {
        if due <= 0 { due = now + delay }
        if next == nil { ahead(iv) }
        guard now >= due - 0.002, let frame = next else { return }
        next = nil
        at = frame.at
        if at == 0 { played += 1 }
        delay = frame.delay
        // (one long late, as after the app was away, is not made up for)
        due = now - due > 0.25 ? now + delay : due + delay
        if frame.image != nil { show(iv, frame) }
        if at == file.count - 1 && file.loops > 0 && played + 1 >= file.loops {
            ended = true
            iv.settle()
        } else { ahead(iv) }
        fit(iv)
    }

    private func show(_ iv: PictureView, _ frame: PictureFrame) {
        guard let image = frame.image else { return }
        shown = frame
        // (the first frame's blur, if it is still under way, comes too late)
        iv.blurredFor = ""
        tinted(iv, image)
    }

    private func ahead(_ iv: PictureView) {
        if decoding { return }
        decoding = true
        decode((at + 1) % file.count, iv) { [weak self] frame in
            self?.decoding = false
            self?.next = frame
        }
    }

    /// The frame shown decoded again where the view's blur is another than it was made with, or, at rest, where the view
    /// has grown past it: one that moves has the next at its size soon enough.
    func fit(_ iv: PictureView) {
        guard let frame = shown else { return }
        if frame.blur == iv.blur && (iv.moving || frame.side >= wanted(iv) - 1.0) { return }
        if again { stale = true; return }
        again = true
        decode(frame.at, iv) { [weak self, weak iv] made in
            guard let self = self else { return }
            self.again = false
            guard let iv = iv, iv.motion === self else { return }
            if self.shown?.at == made.at { self.show(iv, made) }
            if self.stale {
                self.stale = false
                self.fit(iv)
            }
        }
    }

    /// The longer side a frame is wanted at, in pixels: as the view draws it, and no more than the file has.
    private func wanted(_ iv: PictureView) -> Double {
        let side = pictureSide(iv)
        return side > 0 ? min(side, file.most) : file.most
    }

    /// Frame `at` as the view draws it, then `done` on the main queue; nobody told where the picture was let go first.
    private func decode(_ at: Int, _ iv: PictureView, _ done: @escaping (PictureFrame) -> Void) {
        let side = wanted(iv)
        let blur = iv.blur
        let width = geo(iv).w
        let scale = Double(UIScreen.main.scale) * UI.scale
        queue.async { [weak self] in
            guard let frame = self?.read(at, side, blur, width, scale) else { return }
            DispatchQueue.main.async { done(frame) }
        }
    }

    private func read(_ at: Int, _ side: Double, _ blur: Double, _ width: Double, _ scale: Double) -> PictureFrame {
        if source == nil { source = Pictures.reader(file.data) }
        guard let reader = source, let cg = Pictures.thumbnail(reader, at, side) else {
            return PictureFrame(at: at, image: nil, delay: 0.1, side: side, blur: blur)
        }
        var image = UIImage(cgImage: cg)
        // (the blur in the picture's pixels, as showPicture has it)
        if blur > 0, let made = blurred(image, blur * (width > 0 ? Double(cg.width) / width : scale)) { image = made }
        return PictureFrame(at: at, image: image, delay: file.delay(reader, at), side: side, blur: blur)
    }
}

/// The one display link every moving picture is shown by, there only while one moves, and paused while the app is in the
/// background. On the main thread.
final class PictureClock {
    static let shared = PictureClock()
    private let views = NSHashTable<PictureView>.weakObjects()
    private var link: CADisplayLink? = nil
    private var observers: [NSObjectProtocol] = []

    func add(_ iv: PictureView) {
        if views.contains(iv) { return }
        iv.motion?.start()
        views.add(iv)
        if link != nil { return }
        if observers.isEmpty { observe() }
        let made = CADisplayLink(target: self, selector: #selector(PictureClock.tick(_:)))
        made.preferredFramesPerSecond = 60
        made.isPaused = UIApplication.shared.applicationState == .background
        made.add(to: .main, forMode: .common)
        link = made
    }

    func remove(_ iv: PictureView) {
        views.remove(iv)
        if views.allObjects.isEmpty { stop() }
    }

    private func stop() {
        link?.invalidate()
        link = nil
    }

    private func observe() {
        let centre = NotificationCenter.default
        observers.append(centre.addObserver(forName: UIApplication.didEnterBackgroundNotification, object: nil,
                                            queue: .main) { [weak self] _ in self?.link?.isPaused = true })
        observers.append(centre.addObserver(forName: UIApplication.willEnterForegroundNotification, object: nil,
                                            queue: .main) { [weak self] _ in self?.link?.isPaused = false })
    }

    @objc func tick(_ link: CADisplayLink) {
        // (a view that went without a word has left the table)
        let on = views.allObjects
        if on.isEmpty { stop(); return }
        for iv in on { iv.motion?.tick(iv, link.timestamp) }
    }
}

/// A file as it came: its bytes and the type it came as.
final class Fetched {
    let data: Data
    let type: String
    init(_ data: Data, _ type: String) { self.data = data; self.type = type }
}

/// One address on its way: everyone waiting on it (an id, the longer side in pixels each wants, -1 for its size alone,
/// and what to tell), and its download, if it is one.
final class PictureLoad {
    var waiters: [(id: Int, side: Double, done: (Picture?) -> Void)] = []
    var task: URLSessionDataTask? = nil
    /// The same from an origin held to a key (Pins).
    var pinned: PinnedAsk? = nil
}

/// Pictures by address: an app's own file (a path in the bundle), a `file:` URL, a `data:` address, or an http(s) one,
/// fetched with URLSession and kept on disk by its URLCache as the server allows; read and decoded off the main thread,
/// made only as large as they are drawn (ImageIO's thumbnail, so a 4K backdrop on a 1080p screen is decoded at 1080p),
/// and handed back on it. One load an address, however many ask; one nobody waits on any longer is cancelled. An SVG
/// (by its type, its name, or its first bytes) is drawn by the program (EveryUI's VectorArt) through `svg`.
enum Pictures {
    /// The most pixels a picture is decoded at on its longer side, as SvgImage.largest.
    static let largest = 4096.0
    /// Pictures decoded lately, by address, at the largest they were needed: a screen of posters shown again comes from
    /// memory. NSCache lets them go under memory pressure, or past its cost (their pixels' bytes).
    static let decoded: NSCache<NSString, Picture> = {
        let c = NSCache<NSString, Picture>()
        c.totalCostLimit = 192 << 20
        return c
    }()
    /// The files fetched lately, by address: a picture's size read (Image) and its view's picture then decoded take
    /// one download, and one decoded again larger takes none.
    static let fetched: NSCache<NSString, Fetched> = {
        let c = NSCache<NSString, Fetched>()
        c.totalCostLimit = 48 << 20
        return c
    }()
    /// Pictures held as bytes until they are released, by the address each was given (`hold`), on the main thread.
    static var held: [String: Fetched] = [:]
    static let heldScheme = "everyui-bytes:"
    static var holds = 0
    static var loads: [String: PictureLoad] = [:]
    static var waiting = 0
    /// The User-Agent pictures are fetched with (Platform.identify); URLSession's own when empty.
    static var agent = ""
    /// The program's SVG painter, `(address, text, pixels)` (uiPictureHooks), and what it is drawing into meanwhile.
    static var svg: V = .vNull
    static var canvas: ArtCanvas? = nil
    /// The pictures written into the SVG being drawn, decoded already, by their addresses.
    static var written: [String: Picture] = [:]
    /// The program's word on a picture that would not load, `(address, why)`; why is "" for one that came but was
    /// neither a picture nor an SVG.
    static var failed: V = .vNull
    static let session: URLSession = {
        let config = URLSessionConfiguration.default
        let caches = FileManager.default.urls(for: .cachesDirectory, in: .userDomainMask).first
        config.urlCache = URLCache(memoryCapacity: 8 << 20, diskCapacity: 256 << 20,
                                   directory: caches?.appendingPathComponent("everyui-pictures"))
        config.requestCachePolicy = .useProtocolCachePolicy
        // a network gone away leaves a picture waiting no longer than this
        config.timeoutIntervalForRequest = 20
        config.timeoutIntervalForResource = 90
        config.httpMaximumConnectionsPerHost = 6
        return URLSession(configuration: config)
    }()
    static let work = DispatchQueue(label: "everyui-pictures", qos: .utility, attributes: .concurrent)
    static let blurring = DispatchQueue(label: "everyui-blur", qos: .utility)
    static let effects = CIContext(options: nil)
    /// Each picture's sizes logged as it is decoded, where the app was launched with `--picturelog=1` (a check reads it).
    static let logged = CommandLine.arguments.contains("--picturelog=1")

    /// Whether `p` will do for a view wanting `side` pixels on its longer side (-1 its size alone, 0 its whole size).
    static func enough(_ p: Picture, _ side: Double) -> Bool {
        side < 0 || (p.image != nil && (p.whole || (side > 0 && p.side >= side - 1.0)))
    }

    /// The picture at `uri` as `side` wants it, then `done` on the main queue (or at once, from memory); nil where it
    /// cannot be had. The answer is an id to `forget` it by (0 where it was answered at once).
    @discardableResult
    static func want(_ uri: String, _ side: Double, _ done: @escaping (Picture?) -> Void) -> Int {
        var words: String? = nil
        if let p = decoded.object(forKey: uri as NSString) {
            if enough(p, side) { done(p); return 0 }
            // an SVG is drawn again larger from its words, here and now, but for one whose pictures are decoded first
            if p.written { words = p.svg }
            else if let text = p.svg {
                let again = drawSvg(uri, text, side)
                if let again = again { keep(uri, again) }
                done(again ?? p)
                return 0
            }
        }
        waiting += 1
        let id = waiting
        if let load = loads[uri] {
            load.waiters.append((id, side, done))
            return id
        }
        let load = PictureLoad()
        load.waiters.append((id, side, done))
        loads[uri] = load
        if let text = words { got(uri, load, Fetched(Data(text.utf8), "image/svg+xml")) } else { fetch(uri, load) }
        return id
    }

    /// Nobody waits on `id` any longer: a load nobody waits on is given up, its download cancelled.
    static func forget(_ uri: String, _ id: Int) {
        guard id > 0, let load = loads[uri] else { return }
        load.waiters.removeAll { $0.id == id }
        if load.waiters.isEmpty {
            load.task?.cancel()
            load.pinned?.cancel()
            loads.removeValue(forKey: uri)
        }
    }

    static func keep(_ uri: String, _ p: Picture) {
        guard let image = p.image else { return }
        // (one released while it was decoded)
        if uri.hasPrefix(heldScheme) && held[uri] == nil { return }
        if let held = decoded.object(forKey: uri as NSString), held.image != nil, held.side > p.side { return }
        let px = image.size.width * image.scale * image.size.height * image.scale
        decoded.setObject(p, forKey: uri as NSString, cost: Int(px) * 4 + (p.frames?.data.count ?? 0))
    }

    /// `data` held in memory, a picture of type `type`: its address.
    static func hold(_ data: Data, _ type: String) -> String {
        holds += 1
        let uri = heldScheme + String(holds)
        held[uri] = Fetched(data, type)
        return uri
    }

    /// What `uri` holds let go, and the picture decoded from it; nothing for any other address.
    static func release(_ uri: String) {
        if held.removeValue(forKey: uri) != nil { decoded.removeObject(forKey: uri as NSString) }
    }

    /// The file's bytes, from memory, the network, the bundle, a file or the address itself; then `got` on the main
    /// queue.
    static func fetch(_ uri: String, _ load: PictureLoad) {
        if let f = held[uri] ?? fetched.object(forKey: uri as NSString) {
            DispatchQueue.main.async { got(uri, load, f) }
            return
        }
        if uri.hasPrefix("http://") || uri.hasPrefix("https://") {
            guard let u = URL(string: uri) else { failed(uri, load, "not an address"); return }
            var request = URLRequest(url: u)
            // one on an origin held to a key goes by that origin's own session, and is kept in memory alone
            request.timeoutInterval = session.configuration.timeoutIntervalForRequest
            load.pinned = Pins.file(uri, request, agent) { outcome in
                switch outcome {
                case .answered(let response, let data):
                    if response.statusCode < 200 || response.statusCode >= 300 {
                        failed(uri, load, "HTTP " + String(response.statusCode))
                        return
                    }
                    let f = Fetched(data, response.mimeType ?? "")
                    fetched.setObject(f, forKey: uri as NSString, cost: f.data.count)
                    got(uri, load, f)
                case .refused(let why): failed(uri, load, "pinned " + String(why.rawValue))
                case .failed(let why): failed(uri, load, why)
                }
            }
            if load.pinned != nil { return }
            if !agent.isEmpty { request.setValue(agent, forHTTPHeaderField: "User-Agent") }
            let task = session.dataTask(with: request) { data, response, error in
                // given up on (`forget`): nobody waits for it
                if let e = error as NSError?, e.domain == NSURLErrorDomain, e.code == NSURLErrorCancelled { return }
                let status = (response as? HTTPURLResponse)?.statusCode ?? 200
                DispatchQueue.main.async {
                    if let error = error { failed(uri, load, error.localizedDescription) }
                    else if status < 200 || status >= 300 { failed(uri, load, "HTTP " + String(status)) }
                    else {
                        let f = Fetched(data ?? Data(), response?.mimeType ?? "")
                        fetched.setObject(f, forKey: uri as NSString, cost: f.data.count)
                        got(uri, load, f)
                    }
                }
            }
            load.task = task
            task.resume()
            return
        }
        work.async {
            var f: Fetched? = nil
            var why = ""
            if uri.hasPrefix("data:") {
                f = dataAddress(uri)
                if f == nil { why = "not a data: address that can be read" }
            } else {
                let path = uri.hasPrefix("file:") ? (URL(string: uri)?.path ?? "") : bundlePath(uri)
                if let data = FileManager.default.contents(atPath: path) { f = Fetched(data, "") }
                else {
                    why = (FileManager.default.fileExists(atPath: path) ? "could not read " : "no such file ") + path
                }
            }
            DispatchQueue.main.async {
                if let f = f {
                    fetched.setObject(f, forKey: uri as NSString, cost: f.data.count)
                    got(uri, load, f)
                } else { failed(uri, load, why) }
            }
        }
    }

    /// A `data:` address's bytes (base64, or percent-encoded) and its type.
    static func dataAddress(_ uri: String) -> Fetched? {
        guard let comma = uri.firstIndex(of: ",") else { return nil }
        let head = uri[uri.index(uri.startIndex, offsetBy: 5)..<comma].split(separator: ";").map {
            $0.trimmingCharacters(in: .whitespaces)
        }
        let body = String(uri[uri.index(after: comma)...])
        let type = head.first ?? ""
        if head.contains("base64") {
            guard let data = Data(base64Encoded: body, options: .ignoreUnknownCharacters) else { return nil }
            return Fetched(data, type)
        }
        guard let text = body.removingPercentEncoding else { return nil }
        return Fetched(Data(text.utf8), type)
    }

    /// Whether the file is an SVG: by its type, its name, or its first bytes (`<svg`, after a declaration, a comment or
    /// a DOCTYPE), as SvgImage tells one.
    static func isSvg(_ uri: String, _ f: Fetched) -> Bool {
        let lower = uri.lowercased()
        if f.type.lowercased().contains("image/svg+xml") || lower.hasPrefix("data:image/svg+xml") { return true }
        let bare = String(lower.prefix { $0 != "?" && $0 != "#" })
        if !lower.hasPrefix("data:") && bare.hasSuffix(".svg") { return true }
        let head = String(decoding: f.data.prefix(4096), as: UTF8.self)
        var at = head.startIndex
        while at < head.endIndex {
            let rest = head[at...]
            if let c = rest.first, c.isWhitespace || c == "\u{FEFF}" { at = head.index(after: at); continue }
            func past(_ mark: String) -> String.Index? {
                rest.range(of: mark).map { $0.upperBound }
            }
            if rest.hasPrefix("<?") { guard let p = past("?>") else { return false }; at = p }
            else if rest.hasPrefix("<!--") { guard let p = past("-->") else { return false }; at = p }
            else if rest.hasPrefix("<!") { guard let p = past(">") else { return false }; at = p }
            else {
                guard rest.hasPrefix("<") else { return false }
                let name = rest.dropFirst().prefix { !$0.isWhitespace && $0 != ">" && $0 != "/" }
                return name == "svg" || name.hasSuffix(":svg")
            }
        }
        return false
    }

    /// The file came: an SVG drawn by the program here, anything else decoded by ImageIO off the main thread, as large
    /// as the largest any waiter wants (only its size read where none wants pixels).
    static func got(_ uri: String, _ load: PictureLoad, _ f: Fetched) {
        guard loads[uri] === load else { return }
        let side = load.waiters.map { $0.side }.max() ?? -1
        if isSvg(uri, f) {
            if f.data.range(of: Data("data:image/".utf8)) != nil {
                work.async {
                    let found = picturesIn(f.data)
                    DispatchQueue.main.async {
                        guard loads[uri] === load else { return }
                        written = found
                        drawn(uri, load, f)
                        written = [:]
                    }
                }
            } else { drawn(uri, load, f) }
            return
        }
        work.async {
            let p = raster(f.data, side)
            DispatchQueue.main.async {
                if p == nil { tell(uri, "") }
                finish(uri, load, p)
            }
        }
    }

    /// The SVG that came, drawn as large as any that waits for it wants.
    private static func drawn(_ uri: String, _ load: PictureLoad, _ f: Fetched) {
        let side = load.waiters.map { $0.side }.max() ?? -1
        let p = drawSvg(uri, String(decoding: f.data, as: UTF8.self), side)
        if p == nil { tell(uri, "") }
        finish(uri, load, p)
    }

    /// The pictures written into an SVG (`data:image/png;base64,…` in quotes), each decoded whole, by its address as
    /// the program reads it: with the white space round it left off. One in another SVG is none. On any thread.
    private static func picturesIn(_ svg: Data) -> [String: Picture] {
        var found: [String: Picture] = [:]
        let mark = Data("data:image/".utf8)
        func blank(_ byte: UInt8) -> Bool { byte <= 32 }
        var from = svg.startIndex
        while let at = svg.range(of: mark, in: from..<svg.endIndex) {
            from = at.upperBound
            var before = at.lowerBound
            while before > svg.startIndex && blank(svg[before - 1]) { before -= 1 }
            guard before > svg.startIndex, svg[before - 1] == 34 || svg[before - 1] == 39,
                  var end = svg[from...].firstIndex(of: svg[before - 1]) else { continue }
            from = end
            while blank(svg[end - 1]) { end -= 1 }
            let address = String(decoding: svg[at.lowerBound..<end], as: UTF8.self)
            if found[address] != nil { continue }
            if let p = dataAddress(address).flatMap({ raster($0.data, 0) }) { found[address] = p }
        }
        return found
    }

    /// `data` decoded with ImageIO: its natural size from its header (turned as its orientation says), and where
    /// `side` asks for pixels, a picture no larger than that on its longer side (0: its whole size), decoded here and
    /// now rather than as it is first drawn. Nil where ImageIO reads no picture in it. On any thread.
    static func raster(_ data: Data, _ side: Double) -> Picture? {
        guard let source = Pictures.reader(data),
              CGImageSourceGetCount(source) > 0,
              let props = CGImageSourceCopyPropertiesAtIndex(source, 0, nil) as? [CFString: Any],
              var w = (props[kCGImagePropertyPixelWidth] as? NSNumber)?.doubleValue,
              var h = (props[kCGImagePropertyPixelHeight] as? NSNumber)?.doubleValue, w > 0, h > 0 else { return nil }
        if ((props[kCGImagePropertyOrientation] as? NSNumber)?.intValue ?? 1) >= 5 { swap(&w, &h) }
        if side < 0 { return Picture(nil, w, h, 0, false, nil) }
        let most = min(max(w, h), largest)
        let wanted = side > 0 ? min(side, most) : most
        guard let cg = thumbnail(source, 0, wanted) else { return nil }
        let made = Double(max(cg.width, cg.height))
        return Picture(UIImage(cgImage: cg), w, h, made, made >= most - 1.0, nil, PictureFrames(data, source, most))
    }

    /// `data` as ImageIO reads it, nothing it decodes kept by it. On any thread.
    static func reader(_ data: Data) -> CGImageSource? {
        CGImageSourceCreateWithData(data as CFData, [kCGImageSourceShouldCache: false] as CFDictionary)
    }

    /// The source's image `at` (a frame, whole, of one that moves), no larger than `side` pixels on its longer side,
    /// decoded here and now. On any thread, but one source on one at a time.
    static func thumbnail(_ source: CGImageSource, _ at: Int, _ side: Double) -> CGImage? {
        let options: [CFString: Any] = [
            kCGImageSourceCreateThumbnailFromImageAlways: true,
            kCGImageSourceThumbnailMaxPixelSize: Int(side.rounded(.up)),
            kCGImageSourceCreateThumbnailWithTransform: true,
            kCGImageSourceShouldCacheImmediately: true]
        return CGImageSourceCreateThumbnailAtIndex(source, at, options as CFDictionary)
    }

    /// An SVG drawn by the program (AppleArtPen) at `side` pixels on its longer side, and at least its own size times
    /// the screen's scale; nil where it holds no SVG it can draw. On the main queue.
    static func drawSvg(_ uri: String, _ text: String, _ side: Double) -> Picture? {
        guard rtIsFn(svg) else { return nil }
        canvas = nil
        _ = RtGuard("an SVG", svg, [.vStr(uri), .vStr(text), .vDbl(max(0, side))])
        guard let c = canvas, let image = c.picture() else { canvas = nil; return nil }
        canvas = nil
        return Picture(image, c.naturalWidth, c.naturalHeight, Double(max(c.width, c.height)),
                       Double(max(c.width, c.height)) >= largest - 1.0, text, written: c.pictured != nil)
    }

    /// Everyone waiting on `uri` told, and the picture kept.
    static func finish(_ uri: String, _ load: PictureLoad, _ p: Picture?) {
        guard loads[uri] === load else { return }
        loads.removeValue(forKey: uri)
        if let p = p { keep(uri, p) }
        if logged, let p = p {
            let shown = uri.hasPrefix("data:") ? "data:" : String(uri.prefix { $0 != "?" && $0 != "#" })
            let frames: String = p.frames.map { " frames=" + String($0.count) } ?? ""
            print("[ui] picture " + shown + " natural=" + String(Int(p.width)) + "x" + String(Int(p.height)) +
                  " decoded=" + String(Int(p.side)) + (p.svg != nil ? " svg" : "") + frames)
        }
        for w in load.waiters { w.done(p) }
    }

    static func failed(_ uri: String, _ load: PictureLoad, _ why: String) {
        guard loads[uri] === load else { return }
        tell(uri, why.isEmpty ? "it could not be had" : why)
        finish(uri, load, nil)
    }

    /// The program told (it logs each address once, as LoggedAddress shows it).
    static func tell(_ uri: String, _ why: String) {
        if rtIsFn(failed) { _ = RtGuard("a picture's failure", failed, [.vStr(uri), .vStr(why)]) }
        else { print("[ui] picture: " + why) }
    }
}

/// An image node, stretched to its box.
func uiImage(_ uri: V, _ width: V, _ height: V) -> V {
    let iv = PictureView()
    iv.contentMode = .scaleToFill
    place(iv, Geo(w: dbl(width), h: dbl(height)))
    let v = rtView(iv)
    _ = uiSetImageSource(v, uri)
    return v
}

/// The picture the view draws, or none ("", which lets the one it drew go). What it showed is gone at once, so another
/// address's picture never stands in; one already decoded large enough shows at once (a poster shown again); else it
/// is asked for once the turn is over, when the view has the size it is drawn at.
func uiSetImageSource(_ node: V, _ uri: V) -> V {
    if let iv = view(node) as? PictureView { showSource(iv, rtS(uri)) }
    return .vNull
}
func showSource(_ iv: PictureView, _ s: String) {
    if s == iv.uri { return }
    Pictures.forget(iv.uri, iv.waiter)
    iv.uri = s
    iv.ticket += 1
    iv.waiter = 0
    iv.askedAgain = false
    iv.decoded = nil
    iv.blurredFor = ""
    iv.image = nil
    if iv.motion != nil {
        PictureClock.shared.remove(iv)
        iv.motion = nil
    }
    if s.isEmpty { iv.tellMoves(); return }
    // (the same address decoded smaller stands in until it comes larger)
    if let p = Pictures.decoded.object(forKey: s as NSString) {
        showPicture(iv, p)
        if p.image != nil { iv.tell(true) }
        iv.tellMoves()
        if Pictures.enough(p, pictureSide(iv)) { return }
    } else { iv.tellMoves() }
    let ticket = iv.ticket
    DispatchQueue.main.async { [weak iv] in
        if let iv = iv, iv.ticket == ticket { askPicture(iv) }
    }
}

/// The longer side, in the screen's pixels, the view is drawn at; 0 where it has no size yet (the picture's whole
/// size).
func pictureSide(_ v: UIView) -> Double {
    let g = geo(v)
    let longest = max(g.w, g.h) * max(1.0, g.scale)
    return longest <= 0 ? 0 : (longest * Double(UIScreen.main.scale) * UI.scale).rounded(.up)
}

/// The view's picture asked for at the size it is drawn at.
func askPicture(_ iv: PictureView) {
    let side = pictureSide(iv)
    if let p = iv.decoded, Pictures.enough(p, side) { return }
    let ticket = iv.ticket
    Pictures.forget(iv.uri, iv.waiter)
    iv.waiter = Pictures.want(iv.uri, side) { [weak iv] p in
        guard let iv = iv, iv.ticket == ticket else { return }
        iv.waiter = 0
        guard let p = p, p.image != nil else {
            // (one drawn smaller, asked for larger, still is)
            if iv.decoded?.image == nil { iv.tell(false) }
            return
        }
        showPicture(iv, p)
        iv.tell(true)
        iv.tellMoves()
        // decoded for a waiter that wanted less, or before the view grew: once more, at its size
        if !Pictures.enough(p, pictureSide(iv)) && !iv.askedAgain {
            iv.askedAgain = true
            DispatchQueue.main.async { if iv.ticket == ticket { askPicture(iv) } }
        }
    }
}

/// Resized (place): a picture decoded smaller than it is drawn now is asked for again, once the turn is over.
func pictureResized(_ iv: PictureView) {
    iv.motion?.fit(iv)
    guard !iv.uri.isEmpty, !iv.looking, let p = iv.decoded, !Pictures.enough(p, pictureSide(iv)) else { return }
    iv.looking = true
    let ticket = iv.ticket
    DispatchQueue.main.async { [weak iv] in
        guard let iv = iv else { return }
        iv.looking = false
        if iv.ticket == ticket { askPicture(iv) }
    }
}

/// The decoded picture drawn with the view's tint and blur: one that moves, at the frame it has come to.
func showPicture(_ iv: PictureView, _ p: Picture) {
    iv.decoded = p
    guard let image = p.image else { iv.image = nil; return }
    if let frames = p.frames, iv.motion == nil {
        iv.motion = PictureMotion(frames)
        iv.settle()
    }
    if let m = iv.motion, let frame = m.shown?.image {
        tinted(iv, frame)
        m.fit(iv)
        return
    }
    if iv.blur <= 0 {
        iv.blurredFor = ""
        tinted(iv, image)
        return
    }
    // blurred off the main thread: until it is, what it showed stays (nothing, for a new address)
    let key = String(UInt(bitPattern: ObjectIdentifier(image).hashValue)) + "|" + String(iv.blur)
    if iv.blurredFor == key { return }
    iv.blurredFor = key
    let ticket = iv.ticket
    let g = geo(iv)
    // the blur is in the app's units: in the picture's pixels it is as much larger as the picture is to the view
    let perUnit = g.w > 0 ? Double(image.size.width * image.scale) / g.w : Double(UIScreen.main.scale) * UI.scale
    let sigma = iv.blur * perUnit
    Pictures.blurring.async {
        let made = blurred(image, sigma)
        DispatchQueue.main.async {
            if iv.ticket == ticket && iv.blurredFor == key, let made = made { tinted(iv, made) }
        }
    }
}

func tinted(_ iv: PictureView, _ image: UIImage) {
    if let tint = iv.tint {
        iv.tintColor = tint
        iv.image = image.withRenderingMode(.alwaysTemplate)
    } else {
        iv.image = image.withRenderingMode(.alwaysOriginal)
    }
}

/// `image` blurred by a gaussian of deviation `sigma` pixels, its edges held: made smaller first where the blur is wide
/// (a blur that wide leaves nothing the smaller picture lacks), so a backdrop blurs in a few milliseconds. On any
/// thread.
func blurred(_ image: UIImage, _ sigma: Double) -> UIImage? {
    guard let cg = image.cgImage else { return nil }
    var input = CIImage(cgImage: cg)
    let shrink = sigma > 8 ? 8 / sigma : 1.0
    if shrink < 1 { input = input.transformed(by: CGAffineTransform(scaleX: CGFloat(shrink), y: CGFloat(shrink))) }
    let extent = input.extent.integral
    guard let f = CIFilter(name: "CIGaussianBlur") else { return nil }
    f.setValue(input.clampedToExtent(), forKey: kCIInputImageKey)
    f.setValue(sigma * shrink, forKey: kCIInputRadiusKey)
    guard let out = f.outputImage?.cropped(to: extent),
          let made = Pictures.effects.createCGImage(out, from: extent) else { return nil }
    return UIImage(cgImage: made)
}

/// The picture in one colour (`"#rrggbb"`), its transparency kept, or as it is for "".
func uiSetTint(_ node: V, _ hex: V) -> V {
    guard let iv = view(node) as? PictureView else { return .vNull }
    let s = rtS(hex)
    iv.tint = s.isEmpty ? nil : uiColor(s)
    if let p = iv.decoded { iv.blurredFor = ""; showPicture(iv, p) }
    return .vNull
}

/// A gaussian blur of deviation `radius` (the app's units) over an image node's picture, or over all a container draws
/// (Look.blurred), or over a label's letters (WordsRuntime.swift).
func uiSetBlur(_ node: V, _ radius: V) -> V {
    if let l = view(node) as? OutlinedLabel {
        l.hazed = CGFloat(max(0, dbl(radius)))
        return .vNull
    }
    if let n = view(node) as? NodeView {
        let r = CGFloat(max(0, dbl(radius)))
        if r == (n.look?.blurred ?? 0) { return .vNull }
        let look = lookOf(n)
        look.blurred = r
        look.changed()
        return .vNull
    }
    guard let iv = view(node) as? PictureView else { return .vNull }
    let r = max(0, dbl(radius))
    if r == iv.blur { return .vNull }
    iv.blur = r
    if let p = iv.decoded { showPicture(iv, p) }
    return .vNull
}

/// Decode `uri` and report its natural size in pixels (an SVG's own size), 0 x 0 where it cannot be had or decoded
/// (said once, by the program's hook). Only the header is read for it; the view decodes the picture at its size.
func uiLoadImage(_ uri: V, _ loaded: V) throws -> V {
    let s = rtS(uri)
    if s.isEmpty { _ = try RtInvoke(loaded, rtArr([.vDbl(0), .vDbl(0)])); return .vNull }
    let held = RtHeld.hold(loaded)
    Pictures.want(s, -1) { p in
        RtHeld.release(held)
        RtGuard("an image's size", loaded, [.vDbl(p?.width ?? 0), .vDbl(p?.height ?? 0)])
    }
    return .vNull
}

/// The program's SVG painter and its word on a picture that would not load, held for as long as the app runs.
func uiPictureHooks(_ svg: V, _ failed: V) -> V {
    Pictures.svg = svg
    Pictures.failed = failed
    return .vNull
}

/// A picture's bytes held in memory, and let go (`Files.source` with `inMemory`, `Files.release`).
func uiPictureHold(_ bytes: V, _ mime: V) -> V {
    .vStr(Pictures.hold(Data(rtItems(bytes).map { UInt8(truncatingIfNeeded: Int(dbl($0))) }), rtS(mime)))
}
func uiPictureRelease(_ address: V) -> V {
    Pictures.release(rtS(address))
    return .vNull
}

/// The User-Agent pictures are fetched with (Platform.identify).
func uiPictureAgent(_ agent: V) -> V {
    Pictures.agent = rtS(agent)
    return .vNull
}

/// Where an SVG is drawn (AppleArtPen): a bitmap context `width` by `height` pixels, clear, y down as the art has it,
/// with the path being made.
final class ArtCanvas {
    let context: CGContext?
    let width: Int
    let height: Int
    let naturalWidth: Double
    let naturalHeight: Double
    var path = CGMutablePath()
    /// The picture in the SVG being drawn, decoded, by its `data:` address (uiArtPicture).
    var pictured: (String, Picture?)? = nil
    func picture(_ data: String) -> Picture? {
        if let p = pictured, p.0 == data { return p.1 }
        let made = Pictures.written[data] ?? Pictures.dataAddress(data).flatMap { Pictures.raster($0.data, 0) }
        pictured = (data, made)
        return made
    }
    init(_ width: Int, _ height: Int, _ naturalWidth: Double, _ naturalHeight: Double) {
        self.width = max(1, width); self.height = max(1, height)
        self.naturalWidth = naturalWidth; self.naturalHeight = naturalHeight
        context = CGContext(data: nil, width: self.width, height: self.height, bitsPerComponent: 8, bytesPerRow: 0,
                            space: CGColorSpaceCreateDeviceRGB(),
                            bitmapInfo: CGImageAlphaInfo.premultipliedLast.rawValue)
        context?.translateBy(x: 0, y: CGFloat(self.height))
        context?.scaleBy(x: 1, y: -1)
    }
    func picture() -> UIImage? { context?.makeImage().map { UIImage(cgImage: $0) } }
}

func artColor(_ r: V, _ g: V, _ b: V, _ a: V) -> CGColor {
    CGColor(srgbRed: CGFloat(dbl(r) / 255.0), green: CGFloat(dbl(g) / 255.0), blue: CGFloat(dbl(b) / 255.0),
            alpha: CGFloat(dbl(a)))
}

/// A canvas `width` by `height` pixels for the SVG being drawn, whose own size is `naturalWidth` by `naturalHeight`.
func uiArtBegin(_ width: V, _ height: V, _ naturalWidth: V, _ naturalHeight: V) -> V {
    Pictures.canvas = ArtCanvas(Int(dbl(width)), Int(dbl(height)), dbl(naturalWidth), dbl(naturalHeight))
    return .vNull
}
func uiArtMove(_ x: V, _ y: V) -> V {
    Pictures.canvas?.path.move(to: CGPoint(x: dbl(x), y: dbl(y)))
    return .vNull
}
func uiArtLine(_ x: V, _ y: V) -> V {
    Pictures.canvas?.path.addLine(to: CGPoint(x: dbl(x), y: dbl(y)))
    return .vNull
}
func uiArtCurve(_ x1: V, _ y1: V, _ x2: V, _ y2: V, _ x: V, _ y: V) -> V {
    Pictures.canvas?.path.addCurve(to: CGPoint(x: dbl(x), y: dbl(y)), control1: CGPoint(x: dbl(x1), y: dbl(y1)),
                                   control2: CGPoint(x: dbl(x2), y: dbl(y2)))
    return .vNull
}
func uiArtClose() -> V {
    Pictures.canvas?.path.closeSubpath()
    return .vNull
}
/// The path made so far filled in `r g b` (0 to 255) at `a` (0 to 1), by the even-odd rule or the non-zero one.
func uiArtFill(_ r: V, _ g: V, _ b: V, _ a: V, _ evenOdd: V) -> V {
    guard let c = Pictures.canvas, let cx = c.context else { return .vNull }
    cx.addPath(c.path)
    cx.setFillColor(artColor(r, g, b, a))
    cx.fillPath(using: rtB(evenOdd) ? .evenOdd : .winding)
    c.path = CGMutablePath()
    return .vNull
}
/// The path made so far outlined, `width` pixels wide, its ends `cap` and its corners `join` (SVG's names).
func uiArtStroke(_ r: V, _ g: V, _ b: V, _ a: V, _ width: V, _ cap: V, _ join: V) -> V {
    guard let c = Pictures.canvas, let cx = c.context else { return .vNull }
    cx.addPath(c.path)
    cx.setStrokeColor(artColor(r, g, b, a))
    cx.setLineWidth(CGFloat(dbl(width)))
    cx.setLineCap(rtS(cap) == "round" ? .round : rtS(cap) == "square" ? .square : .butt)
    cx.setLineJoin(rtS(join) == "round" ? .round : rtS(join) == "bevel" ? .bevel : .miter)
    cx.setMiterLimit(4)
    cx.strokePath()
    c.path = CGMutablePath()
    return .vNull
}

/// A picture written into the SVG being drawn, its width or its height in pixels; 0 where it cannot be decoded.
func uiArtPictureSide(_ data: V, _ high: V) -> V {
    guard let p = Pictures.canvas?.picture(rtS(data)) else { return .vDbl(0) }
    return .vDbl(rtB(high) ? p.height : p.width)
}
/// That picture drawn at `at` (x, y, width, height) through the affine `matrix` (a to f), cut to `box` where `cut`.
func uiArtPicture(_ data: V, _ matrix: V, _ at: V, _ box: V, _ cut: V, _ opacity: V) -> V {
    let (m, r, b) = (rtItems(matrix).map { CGFloat(dbl($0)) }, rtItems(at).map { CGFloat(dbl($0)) },
                     rtItems(box).map { CGFloat(dbl($0)) })
    guard let c = Pictures.canvas, let cx = c.context, let image = c.picture(rtS(data))?.image?.cgImage,
          m.count == 6, r.count == 4, b.count == 4 else { return .vNull }
    cx.saveGState()
    cx.concatenate(CGAffineTransform(a: m[0], b: m[1], c: m[2], d: m[3], tx: m[4], ty: m[5]))
    if rtB(cut) { cx.clip(to: CGRect(x: b[0], y: b[1], width: b[2], height: b[3])) }
    cx.setAlpha(CGFloat(dbl(opacity)))
    cx.interpolationQuality = .high
    // (Core Graphics draws a picture from its foot up, and the canvas runs down)
    cx.translateBy(x: r[0], y: r[1] + r[3])
    cx.scaleBy(x: 1, y: -1)
    cx.draw(image, in: CGRect(x: 0, y: 0, width: r[2], height: r[3]))
    cx.restoreGState()
    return .vNull
}

// MARK: - platform

/// The root's size: the screen's, less the safe area on an iPhone or an iPad (RootViewController places the root
/// inside it), or the `--viewport` asked for.
func uiScreenWidth() -> V { .vDbl(Double((UI.viewport ?? uiRootSize()).width) / UI.units) }
func uiScreenHeight() -> V { .vDbl(Double((UI.viewport ?? uiRootSize()).height) / UI.units) }
/// Points to a unit, 1 but on an Apple TV laid out at a height of the app's own (UI.units).
func uiUnitPoints() -> V { .vDbl(UI.units) }
func uiRootSize() -> CGSize {
    if let root = UI.root, root.bounds.width > 0 { return root.bounds.size }
    return UIScreen.main.bounds.size
}

func uiLog(_ message: V) -> V {
    print("[ui] " + rtS(message))
    return .vNull
}

/// Milliseconds on a monotonic clock — the animation clock.
func uiTicks() -> V { .vDbl(CACurrentMediaTime() * 1000.0) }

/// `f()` once `seconds` have passed, on the main queue (Platform.after), held for the collector until then; what it
/// throws is reported with the timer and who set it (RtTimerRun).
func uiAfter(_ seconds: V, _ f: V) -> V {
    let held = RtHeld.hold(f)
    RtTimers.next += 1
    let id = RtTimers.next
    let s = max(0.0, dbl(seconds))
    DispatchQueue.main.asyncAfter(deadline: .now() + s) {
        RtHeld.release(held)
        RtTimerRun(id, s, f)
    }
    return .vNull
}

/// `f()` on the main queue's next turn, after what runs now and what was asked for before it (Platform.later and
/// afterTurn, as Android's Handler.post and the desktop's runLater), held for the collector until then. It ran at once
/// here, inside whatever asked, so a step that waits for its component to be put on the screen ran before it was, and
/// a step that asks for the next one recursed.
func uiLater(_ f: V) -> V {
    let held = RtHeld.hold(f)
    RtTimers.next += 1
    let id = RtTimers.next
    DispatchQueue.main.async {
        RtHeld.release(held)
        RtTimerRun(id, 0, f)
    }
    return .vNull
}

func uiFreezeSeconds() -> V { .vDbl(UI.freeze) }

#if os(iOS)
/// What ticks as a wheel turned by a finger passes a value (uiHapticTick): one kept, as making one takes a moment.
enum SelectionTick {
    static let generator = UISelectionFeedbackGenerator()
}
#endif
/// An iPhone's selection tick, as its System Haptics setting has it; nothing on an Apple TV.
func uiHapticTick() -> V {
    #if os(iOS)
    SelectionTick.generator.selectionChanged()
    #endif
    return .vNull
}

/// Whether Reduce Motion is on in Accessibility.
func uiReduceMotion() -> V { .vBool(UIAccessibility.isReduceMotionEnabled) }

func uiRandom() -> V { .vDbl(Double.random(in: 0..<1)) }
func uiSqrt(_ x: V) -> V { rtSqrt(x) }
func uiPow(_ x: V, _ y: V) -> V { rtPow(x, y) }
func uiSin(_ x: V) -> V { rtSin(x) }
func uiCos(_ x: V) -> V { rtCos(x) }

// MARK: - the network module (network/native): WebSocket and HTTP over URLSession, callbacks on the main queue

final class SocketBox {
    var task: URLSessionWebSocketTask? = nil
    let onOpen: V
    let onText: V
    let onClose: V
    var opened = false
    var finished = false
    /// Closed from this side (uiSocketClose): its end is a normal closure, whatever URLSession says of the cancel.
    var closing = false
    /// When something last came from the server, by the display's clock (NetworkWatch.ask).
    var heard = 0.0
    /// One to an origin held to a key: why it was refused, once it has failed, and how it is asked for again after a 401
    /// (once; whether it will be).
    var refusal: () -> PinRefusal? = { nil }
    var again: (() -> Void)? = nil
    init(_ onOpen: V, _ onText: V, _ onClose: V) {
        self.onOpen = onOpen; self.onText = onText; self.onClose = onClose
    }
}

final class SocketDelegate: NSObject, URLSessionWebSocketDelegate {
    static let shared = SocketDelegate()
    var boxes: [ObjectIdentifier: SocketBox] = [:]
    static let session = URLSession(configuration: .default, delegate: SocketDelegate.shared, delegateQueue: OperationQueue.main)

    func box(_ task: URLSessionTask) -> SocketBox? { boxes[ObjectIdentifier(task)] }

    /// `b` on `task`, started: a message as large as a server sends, where URLSession would refuse one past a megabyte
    /// and drop the line.
    func start(_ b: SocketBox, _ task: URLSessionWebSocketTask) {
        NetworkWatch.watch()
        task.maximumMessageSize = 64 * 1024 * 1024
        if let before = b.task { boxes.removeValue(forKey: ObjectIdentifier(before)) }
        b.task = task
        boxes[ObjectIdentifier(task)] = b
        task.resume()
    }

    /// `b` opened to an origin held to a key, on that origin's own session, with `fresh` headers after a 401.
    func open(_ b: SocketBox, _ server: PinnedServer, _ request: URLRequest, _ fresh: PinHeaders?) {
        PinnedSession.sockets = self
        let mark = server.refresh.mark
        switch server.socket(request, fresh) {
        case .failure(let why):
            let held = [RtHeld.hold(b.onOpen), RtHeld.hold(b.onText), RtHeld.hold(b.onClose)]
            DispatchQueue.main.async {
                for h in held { RtHeld.release(h) }
                Pins.said(server.line.address, why)
                self.finish(b, 1006, why.words)
            }
        case .success(let (task, refusal)):
            b.refusal = {
                let why = refusal()
                if let why = why { Pins.said(server.line.address, why) }
                return why
            }
            b.again = fresh != nil ? nil : {
                server.refresh.after(mark) { headers in
                    guard let headers = headers, !b.closing else { self.finish(b, 1006, "HTTP 401"); return }
                    self.open(b, server, request, headers)
                }
            }
            start(b, task)
        }
    }

    func urlSession(_ session: URLSession, webSocketTask: URLSessionWebSocketTask, didOpenWithProtocol protocol: String?) {
        guard let b = box(webSocketTask) else { return }
        b.opened = true
        RtGuard("a socket", b.onOpen, [])
        receive(b)
    }

    func urlSession(_ session: URLSession, webSocketTask: URLSessionWebSocketTask, didCloseWith closeCode: URLSessionWebSocketTask.CloseCode, reason: Data?) {
        guard let b = box(webSocketTask) else { return }
        let text = reason.flatMap { String(data: $0, encoding: .utf8) } ?? ""
        finish(b, closeCode.rawValue, text)
    }

    func urlSession(_ session: URLSession, task: URLSessionTask, didCompleteWithError error: Error?) {
        guard let b = box(task) else { return }
        if !b.opened, !b.closing, (task.response as? HTTPURLResponse)?.statusCode == 401, let again = b.again {
            b.again = nil
            again()
            return
        }
        finish(b, 1006, b.refusal()?.words ?? error?.localizedDescription ?? "closed")
    }

    func receive(_ b: SocketBox) {
        b.task?.receive { result in
            DispatchQueue.main.async {
                if b.finished { return }
                b.heard = CACurrentMediaTime()
                switch result {
                case .success(.string(let s)):
                    RtGuard("a socket", b.onText, [.vStr(s)])
                    self.receive(b)
                case .success(.data(let d)):
                    RtGuard("a socket", b.onText, [.vStr(String(data: d, encoding: .utf8) ?? "")])
                    self.receive(b)
                case .success: self.receive(b)
                case .failure(let e): self.finish(b, 1006, e.localizedDescription)
                }
            }
        }
    }

    func finish(_ b: SocketBox, _ code: Int, _ reason: String) {
        if b.finished { return }
        b.finished = true
        if let task = b.task { boxes.removeValue(forKey: ObjectIdentifier(task)) }
        b.again = nil
        if b.closing { RtGuard("a socket", b.onClose, [.vInt(1000), .vStr("closed")]) }
        else { RtGuard("a socket", b.onClose, [.vInt(code), .vStr(reason)]) }
    }
}

func uiSocketOpen(_ url: V, _ onOpen: V, _ onText: V, _ onClose: V) -> V {
    guard let u = URL(string: rtS(url)) else {
        RtGuard("a socket", onClose, [.vInt(1006), .vStr("bad url: " + rtS(url))])
        return .vNull
    }
    let box = SocketBox(onOpen, onText, onClose)
    switch Pins.at(rtS(url), u) {
    case .free: SocketDelegate.shared.start(box, SocketDelegate.session.webSocketTask(with: u))
    case .server(let server): SocketDelegate.shared.open(box, server, URLRequest(url: u), nil)
    case .astray:
        RtGuard("a socket", onClose, [.vInt(1006), .vStr(PinRefusal.origin.words)])
        return .vNull
    }
    return .vRef(box)
}

func uiSocketSend(_ h: V, _ text: V) -> V {
    // a send that fails has lost the line: closed, as a read that fails closes it, so the durable client reconnects
    if case .vRef(let o) = h, let b = o as? SocketBox, !b.finished {
        b.task?.send(.string(rtS(text))) { error in
            guard let error = error else { return }
            DispatchQueue.main.async { SocketDelegate.shared.finish(b, 1006, error.localizedDescription) }
        }
    }
    return .vNull
}

func uiSocketClose(_ h: V) -> V {
    if case .vRef(let o) = h, let b = o as? SocketBox, !b.finished {
        b.closing = true
        b.task?.cancel(with: .normalClosure, reason: nil)
    }
    return .vNull
}

/// One request through URLSession (uiHttp, uiHttpBytes), then `answer(status, headersJson, data, why)` on the main
/// queue: the status the server gave with its headers (a JSON object of names to values) and its body, or -1 and why
/// where no answer came (no connection, no such host, a refused certificate, App Transport Security, the time up),
/// which the network module fails the task with. URLSession follows redirects and gives up after a minute without a
/// byte (`timeoutInterval`), as Spice's client keeps its minute elsewhere. One to an origin held to a key goes by that
/// origin's own session (Pins), which follows no redirect; refused, its status is the refusal's number (PinRefusal).
func uiRequest(_ method: V, _ url: V, _ headersJson: V, _ body: Data?,
               _ answer: @escaping (Int, String, Data?, String) -> Void) {
    guard let u = URL(string: rtS(url)), u.scheme != nil else {
        answer(-1, "{}", nil, "not an address: " + rtS(url))
        return
    }
    var request = URLRequest(url: u)
    request.httpMethod = rtS(method)
    request.timeoutInterval = 60
    var own: PinHeaders = []
    if let data = rtS(headersJson).data(using: .utf8),
       let headers = try? JSONSerialization.jsonObject(with: data) as? [String: Any] {
        for (k, v) in headers { own.append((name: k, value: "\(v)")) }
    }
    request.httpBody = body
    func told(_ http: HTTPURLResponse, _ data: Data?) {
        var headers: [String: String] = [:]
        http.allHeaderFields.forEach { headers["\($0.key)"] = "\($0.value)" }
        let json = (try? JSONSerialization.data(withJSONObject: headers)).map {
            String(decoding: $0, as: UTF8.self)
        }
        answer(http.statusCode, json ?? "{}", data, "")
    }
    switch Pins.at(rtS(url), u) {
    case .free: break
    case .astray:
        answer(PinRefusal.origin.rawValue, "{}", nil, "")
        return
    case .server(let server):
        server.ask(request, own) { outcome in
            switch outcome {
            case .answered(let http, let data): told(http, data)
            case .refused(let why): answer(why.rawValue, "{}", nil, "")
            case .failed(let why): answer(-1, "{}", nil, why)
            }
        }
        return
    }
    for h in own { request.setValue(h.value, forHTTPHeaderField: h.name) }
    URLSession.shared.dataTask(with: request) { data, response, error in
        DispatchQueue.main.async {
            guard error == nil, let http = response as? HTTPURLResponse else {
                answer(-1, "{}", nil, error?.localizedDescription ?? "no answer")
                return
            }
            told(http, data)
        }
    }.resume()
}

/// `done(status, headersJson, body)`: the body as UTF-8 text, or why where no answer came (status -1). `done` is held
/// for the collector while the request is under way. A long body is read off the main thread.
func uiHttp(_ method: V, _ url: V, _ headersJson: V, _ body: V, _ hasBody: V, _ done: V) -> V {
    let held = RtHeld.hold(done)
    uiRequest(method, url, headersJson, hasBody.rtTrue ? Data(rtS(body).utf8) : nil) { status, headers, data, why in
        OffMain.work(data?.count ?? 0, {
            status < 0 ? why : String(decoding: data ?? Data(), as: UTF8.self)
        }) { text in
            RtHeld.release(held)
            RtGuard("a request", done, [.vInt(status), .vStr(headers), .vStr(text)])
        }
    }
    return .vNull
}

/// The same with a body of bytes (`hasBody`), or an answer wanted as bytes (`binary`) as well as text:
/// `done(status, headersJson, text, bytes)`, a Scala `Array[Byte]`'s numbers from -128 to 127.
func uiHttpBytes(_ method: V, _ url: V, _ headersJson: V, _ body: V, _ hasBody: V, _ binary: V, _ done: V) -> V {
    let sent = hasBody.rtTrue ? Data(rtItems(body).map { UInt8(truncatingIfNeeded: Int(rtDouble($0))) }) : nil
    let wanted = binary.rtTrue
    let held = RtHeld.hold(done)
    uiRequest(method, url, headersJson, sent) { status, headers, data, why in
        OffMain.work(data?.count ?? 0, { () -> (String, [V]) in
            (status < 0 ? why : String(decoding: data ?? Data(), as: UTF8.self),
             wanted ? (data ?? Data()).map { V.vInt(Int(Int8(bitPattern: $0))) } : [])
        }) { text, bytes in
            RtHeld.release(held)
            RtGuard("a request", done, [.vInt(status), .vStr(headers), .vStr(text), rtArr(bytes)])
        }
    }
    return .vNull
}

// MARK: - servers held to a key (Network.origins): PinRuntime.swift's sessions, for the program's origins

/// The program's origins as they were last told (`uiPinOrigin`), and its word on an address: every request, picture and
/// socket is looked up here before it is made. Lent its hooks with the first `Network.origins`; without them there are
/// none.
enum Pins {
    /// `address => its pinned origin's own address, or ""` (telling the origins again where they have changed), `an
    /// origin's address => its headers now, name and value in turn, or null`, and `(address, ticket)`, which asks its
    /// `refreshed` and answers with uiPinRenewed.
    static var find: V = .vNull
    static var headers: V = .vNull
    static var renew: V = .vNull
    static var servers: [String: PinnedServer] = [:]
    /// Those being told, until uiPinEnd.
    static var next: [String: PinnedServer] = [:]
    static var patience = 20.0
    /// What waits for the program's `refreshed`, by ticket.
    static var tickets: [Int: (PinHeaders?) -> Void] = [:]
    static var ticket = 0

    typealias Place = PinPlace

    /// Where `text`, which URLSession reads as `url`, is.
    static func at(_ text: String, _ url: URL) -> Place {
        guard rtIsFn(find) else { return .free }
        // (no answer is a failure of the program's, not a word that it is free)
        guard case .vStr(let said) = RtGuard("a pinned origin", find, [.vStr(text)]) else { return .astray }
        var connects = ""
        if let scheme = url.scheme?.lowercased(), scheme == "https" || scheme == "wss", let host = url.host {
            let bare = host.trimmingCharacters(in: CharacterSet(charactersIn: "[]"))
            let whole = bare.contains(":") ? "[" + bare + "]" : bare
            let asked = "https://" + whole + ":" + String(url.port ?? 443)
            guard case .vStr(let on) = RtGuard("a pinned origin", find, [.vStr(asked)]) else { return .astray }
            connects = on
        }
        if said.isEmpty && connects.isEmpty { return .free }
        guard said == connects, let server = servers[said] else { return .astray }
        return .server(server)
    }

    /// The file `request` asks for, where it is on a pinned origin, with `agent` as its User-Agent (the origin's own for
    /// ""): `done` once, and what to give up on; nil where it is on none, and the caller's to fetch.
    static func file(_ text: String, _ request: URLRequest, _ agent: String,
                     _ done: @escaping (PinOutcome) -> Void) -> PinnedAsk? {
        guard let url = request.url else { return nil }
        switch at(text, url) {
        case .free: return nil
        case .server(let server): return server.ask(request, agent.isEmpty ? [] : [(name: "User-Agent", value: agent)], done)
        case .astray:
            let asked = PinnedAsk()
            DispatchQueue.main.async { if !asked.stopped { done(.refused(.origin)) } }
            return asked
        }
    }

    /// Name and value in turn, as pairs; nil for null.
    static func pairs(_ v: V) -> PinHeaders? {
        guard case .vArr = v else { return nil }
        let all = rtItems(v).map(rtS)
        return stride(from: 0, to: all.count - 1, by: 2).map { (name: all[$0], value: all[$0 + 1]) }
    }

    /// A socket refused, said in the log: what opened it hears only that it closed.
    static func said(_ address: String, _ why: PinRefusal) { print("[ui] socket: " + address + ": " + why.words) }
}

func uiPinHooks(_ patience: V, _ find: V, _ headers: V, _ renew: V) -> V {
    Pins.patience = dbl(patience)
    Pins.find = find
    Pins.headers = headers
    Pins.renew = renew
    return .vNull
}

/// The origins told again, each by uiPinOrigin, then uiPinEnd: one whose keys and strictness are the same goes on with
/// its connections, and one whose keys changed, or that is gone, has them closed.
func uiPinBegin() -> V {
    Pins.next = [:]
    return .vNull
}

func uiPinOrigin(_ address: V, _ literal: V, _ keys: V, _ strict: V) -> V {
    let at = rtS(address), held = rtItems(keys).map(rtS), isStrict = strict.rtTrue
    var line = PinnedLine(at, held, isStrict, rtS(literal))
    if let before = Pins.servers[at]?.line, before.keys == held, before.strict == isStrict { line = before }
    let refresh = PinRefresh(Pins.patience) { answer in
        Pins.ticket += 1
        Pins.tickets[Pins.ticket] = answer
        RtGuard("a pinned origin's refresh", Pins.renew, [.vStr(at), .vInt(Pins.ticket)])
    }
    Pins.next[at] = PinnedServer(line, refresh) {
        Pins.pairs(RtGuard("a pinned origin's headers", Pins.headers, [.vStr(at)]))
    }
    return .vNull
}

func uiPinEnd() -> V {
    let before = Pins.servers
    Pins.servers = Pins.next
    Pins.next = [:]
    for (at, server) in before where Pins.servers[at]?.line !== server.line { server.line.close() }
    return .vNull
}

/// `refreshed` answered: the headers, name and value in turn, or none where `some` is false. The first answer counts.
func uiPinRenewed(_ ticket: V, _ some: V, _ headers: V) -> V {
    guard let answer = Pins.tickets.removeValue(forKey: Int(dbl(ticket))) else { return .vNull }
    answer(some.rtTrue ? Pins.pairs(headers) : nil)
    return .vNull
}

// MARK: - what is kept sealed (SecureKeys, SealedStore): SealRuntime.swift's, off the main queue

private func uiData(_ bytes: V) -> Data { Data(rtItems(bytes).map { UInt8(truncatingIfNeeded: Int(rtDouble($0))) }) }

/// `work` done on the sealing's queue, in the order it is asked, then `done` told what `said` makes of it on the main
/// queue, where alone the program's values are made.
private func uiSealWork<T>(_ done: V, _ work: @escaping () -> T, _ said: @escaping (T) -> [V]) -> V {
    let held = RtHeld.hold(done)
    SealWork.queue.async {
        let came = work()
        DispatchQueue.main.async {
            RtHeld.release(held)
            RtGuard("something sealed", done, said(came))
        }
    }
    return .vNull
}

/// `done(status, bytes)`: 0, the Keychain's status, or 1 where the bytes do not open, 2 where there is no such key and 3
/// where the sealing itself failed.
private func uiSealBytes(_ done: V, _ work: @escaping () throws -> (Int, Data)) -> V {
    uiSealWork(done, { () -> (Int, Data) in
        do { return try work() }
        catch let e as KeychainProblem { return (Int(e.status), Data()) }
        catch { return (3, Data()) }
    }, { came in [.vInt(came.0), rtArr(came.1.map { V.vInt(Int(Int8(bitPattern: $0))) })] })
}

func uiSeal(_ name: V, _ plain: V, _ done: V) -> V {
    let n = rtS(name), bytes = uiData(plain)
    return uiSealBytes(done) { (0, try Sealing.seal(try SealKeys.make(n), bytes)) }
}

func uiUnseal(_ name: V, _ box: V, _ done: V) -> V {
    let n = rtS(name), bytes = uiData(box)
    return uiSealBytes(done) {
        guard let key = try SealKeys.find(n) else { return (2, Data()) }
        guard let plain = Sealing.open(key, bytes) else { return (1, Data()) }
        return (0, plain)
    }
}

func uiSealForget(_ name: V, _ done: V) -> V {
    let n = rtS(name)
    return uiSealBytes(done) {
        try SealKeys.forget(n)
        return (0, Data())
    }
}

/// 0 where the Keychain keeps keys for this app, or the status it refuses with.
func uiSealUsable() -> V { .vInt(Int(SealKeys.usable())) }

/// What a record's call came to: why it failed, or "".
private func uiSealedWhy(_ work: () throws -> Void) -> String {
    do {
        try work()
        return ""
    } catch let e as SealProblem { return e.words }
    catch { return error.localizedDescription }
}

/// `done(why)`, "" once the record is on the disk.
func uiSealedPut(_ place: V, _ store: V, _ id: V, _ box: V, _ done: V) -> V {
    let p = rtS(place), s = rtS(store), i = rtS(id), bytes = uiData(box)
    return uiSealWork(done, { uiSealedWhy { try SealFiles.at(p).put(s, i, bytes) } }, { [.vStr($0)] })
}

/// `done(why, found, bytes)`.
func uiSealedGet(_ place: V, _ store: V, _ id: V, _ done: V) -> V {
    let p = rtS(place), s = rtS(store), i = rtS(id)
    return uiSealWork(done, { () -> (String, Data?) in
        var box: Data? = nil
        let why = uiSealedWhy { box = try SealFiles.at(p).get(s, i) }
        return (why, box)
    }, { came in
        [.vStr(came.0), .vBool(came.1 != nil), rtArr((came.1 ?? Data()).map { V.vInt(Int(Int8(bitPattern: $0))) })]
    })
}

func uiSealedDelete(_ place: V, _ store: V, _ id: V, _ done: V) -> V {
    let p = rtS(place), s = rtS(store), i = rtS(id)
    return uiSealWork(done, { uiSealedWhy { try SealFiles.at(p).delete(s, i) } }, { [.vStr($0)] })
}

/// `done(why, ids)`.
func uiSealedIds(_ place: V, _ store: V, _ done: V) -> V {
    let p = rtS(place), s = rtS(store)
    return uiSealWork(done, { () -> (String, [String]) in
        var ids: [String] = []
        let why = uiSealedWhy { ids = try SealFiles.at(p).ids(s) }
        return (why, ids)
    }, { came in [.vStr(came.0), rtArr(came.1.map { V.vStr($0) })] })
}

func uiSealedClear(_ place: V, _ store: V, _ done: V) -> V {
    let p = rtS(place), s = rtS(store)
    return uiSealWork(done, { uiSealedWhy { try SealFiles.at(p).clear(s) } }, { [.vStr($0)] })
}

/// The app opened at `path` by the system (a notification pressed): where it starts, or, where the program has asked for
/// that already, told to it.
func uiOpenAt(_ path: String) {
    if rtIsFn(UI.opener) { RtGuard("a path opened", UI.opener, [.vStr(path)]) } else { UI.openPath = path }
}

/// The path the app was opened at so far, or "", and `f(path)` for each after (Platform.path).
func uiOnOpenPath(_ f: V) -> V {
    _ = RtHeld.hold(f)   // held for the collector for good, as the hook is
    UI.opener = f
    return .vStr(UI.openPath)
}

/// `--<name>=value` on the launch, or "".
func uiLaunchArg(_ name: V) -> V {
    let prefix = "--" + rtS(name) + "="
    for a in CommandLine.arguments where a.hasPrefix(prefix) { return .vStr(String(a.dropFirst(prefix.count))) }
    return .vStr("")
}

func uiQuit() -> V { exit(0) }

/// The character at a Unicode code point, as a string.
func uiChr(_ codePoint: V) -> V {
    guard let scalar = Unicode.Scalar(UInt32(rtDouble(codePoint))) else { return .vStr("") }
    return .vStr(String(Character(scalar)))
}

/// Milliseconds since the epoch as local `yyyy-MM-dd HH:mm:ss`, by one formatter made once (each is costly to make):
/// in digits and the Gregorian calendar whatever the device's language, its zone set again as the device's changes.
let uiLocalFormat: DateFormatter = {
    let f = DateFormatter()
    f.locale = Locale(identifier: "en_US_POSIX")
    f.calendar = Calendar(identifier: .gregorian)
    f.dateFormat = "yyyy-MM-dd HH:mm:ss"
    return f
}()

func uiLocalDateTime(_ millis: V) -> V {
    let zone = TimeZone.current
    if uiLocalFormat.timeZone != zone { uiLocalFormat.timeZone = zone }
    return .vStr(uiLocalFormat.string(from: Date(timeIntervalSince1970: rtDouble(millis) / 1000.0)))
}

/// How far the device's clock is ahead of UTC at `millis`, in milliseconds, to the second as uiLocalDateTime has it.
func uiZoneOffset(_ millis: V) -> V {
    let moment = Date(timeIntervalSince1970: (rtDouble(millis) / 1000.0).rounded(.down))
    return .vDbl(Double(TimeZone.current.secondsFromGMT(for: moment)) * 1000.0)
}

/// The time zone the device is in, as IANA names it ("America/Chicago").
func uiTimeZone() -> V {
    return .vStr(TimeZone.current.identifier)
}

// MARK: - keys: the remote's presses, and a keyboard's, to one hook (everyui.focus.Focus)

func uiOnKey(_ f: V) -> V {
    UI.key = f
    return .vNull
}

/// RootViewController's presses, by the web's names. On an Apple TV the remote's: Menu is Back, and tvOS's (leaving the
/// app) only when the app does not take it. On an iPhone or an iPad a keyboard's (a hardware one, or the Mac's on the
/// simulator), by the key: Escape is Escape there, and Return is Enter. The emitted program's closures are objects
/// (rtIsFn), so the hook is asked for as one.
func uiKeyEvent(_ press: UIPress, _ pressed: Bool) -> Bool {
    guard rtIsFn(UI.key) else { return false }
    var name = ""
    if let key = press.key {
        let flags = key.modifierFlags
        UI.modifiers = (flags.contains(.control), flags.contains(.command), flags.contains(.alternate),
                        flags.contains(.shift))
        UI.option = uiOptionOf(key)
    }
    defer { UI.option = "" }
    #if os(tvOS)
    name = uiRemoteName(press)
    if name.isEmpty, let key = press.key { name = uiKeyName(key) }
    #else
    if let key = press.key { name = uiKeyName(key) }
    if name.isEmpty { name = uiRemoteName(press) }
    #endif
    if name.isEmpty { return false }
    // Return in a field of one line is its own (FieldBox.textFieldShouldReturn), which tells the app: heard here as
    // well, the app would have it twice
    if name == "Enter" && fieldTakesReturn() { return false }
    if pressed { Panes.acting.pressed.insert(name) } else { Panes.acting.pressed.remove(name) }
    #if os(iOS)
    if pressed {
        PlainTip.hide()
        // (one iPadOS has just run as a shortcut of the app's)
        if UI.modifiers.1 && Shortcuts.said(name, false) { return true }
    }
    let option = UI.option
    var taken = uiKey(name, pressed)
    if let key = press.key { KeyHold.heard(key, name, pressed, taken, option) }
    // the Copy key the app had no use for copies the words selected
    if !taken && pressed { taken = wordsCopyKey(name) }
    return taken
    #else
    return uiKey(name, pressed)
    #endif
}

/// Something of the system's goes up over the app (uiEditText, uiFilePick): what is down is let go, once the press that
/// opened it has been handled, as its release is told to what is over the app and never to it. Left down, the next OK was
/// taken for the same press held on, and did nothing.
func uiPressesOver() {
    #if os(iOS)
    KeyHold.stop()
    #endif
    let pane = Panes.acting
    DispatchQueue.main.async {
        let down = pane.pressed
        pane.pressed = []
        pane.within { for name in down { uiKey(name, false) } }
    }
}

/// A remote's press by the web's name, or "".
func uiRemoteName(_ press: UIPress) -> String {
    switch press.type {
    case .select: return "Enter"
    case .upArrow: return "ArrowUp"
    case .downArrow: return "ArrowDown"
    case .leftArrow: return "ArrowLeft"
    case .rightArrow: return "ArrowRight"
    case .playPause: return "MediaPlayPause"
    case .menu: return "Back"
    default: return ""
    }
}

/// A keyboard's key by the web's name (KeyboardEvent.key): the named keys by their names, any other by what it types.
func uiKeyName(_ key: UIKey) -> String {
    switch key.keyCode {
    case .keyboardUpArrow: return "ArrowUp"
    case .keyboardDownArrow: return "ArrowDown"
    case .keyboardLeftArrow: return "ArrowLeft"
    case .keyboardRightArrow: return "ArrowRight"
    case .keyboardReturnOrEnter, .keypadEnter: return "Enter"
    case .keyboardEscape: return "Escape"
    case .keyboardTab: return "Tab"
    case .keyboardDeleteOrBackspace: return "Backspace"
    case .keyboardDeleteForward: return "Delete"
    case .keyboardSpacebar: return " "
    case .keyboardHome: return "Home"
    case .keyboardEnd: return "End"
    case .keyboardPageUp: return "PageUp"
    case .keyboardPageDown: return "PageDown"
    case .keyboardLeftShift, .keyboardRightShift: return "Shift"
    case .keyboardLeftControl, .keyboardRightControl: return "Control"
    case .keyboardLeftAlt, .keyboardRightAlt: return "Alt"
    case .keyboardLeftGUI, .keyboardRightGUI: return "Meta"
    default:
        let typed = key.characters.isEmpty ? key.charactersIgnoringModifiers : key.characters
        let control = typed.unicodeScalars.first.map { CharacterSet.controlCharacters.contains($0) } ?? true
        return typed.count == 1 && !control ? typed : ""
    }
}

/// What Option, without Control or Command, makes of a letter or a digit: the key without it on the person's layout (a
/// letter outside the Latin ones by its place on a US keyboard, a digit's key its digit), a line's end, and the character
/// it types, "Dead" for an accent waiting for the next key. "" for any other key.
func uiOptionOf(_ key: UIKey) -> String {
    let flags = key.modifierFlags
    if !flags.contains(.alternate) || flags.contains(.control) || flags.contains(.command) { return "" }
    let place = key.keyCode.rawValue   // the keyboard's own number for it (USB HID): A to Z from 4, 1 to 9 and 0 from 30
    var plain = ""
    if place >= 30 && place <= 39 {
        plain = String((place - 29) % 10)
    } else {
        let typed = key.charactersIgnoringModifiers.lowercased()
        if typed.count == 1, let c = typed.unicodeScalars.first, c.properties.isAlphabetic {
            if c.value > 0x24f && place >= 4 && place <= 29 {
                plain = String(UnicodeScalar(UInt8(93 + place)))
            } else {
                plain = typed
            }
        }
    }
    if plain.isEmpty { return "" }
    return plain + "\n" + (key.characters.isEmpty ? "Dead" : key.characters)
}

/// A key pressed or released, by the web's name, told to the program: whether it took it.
@discardableResult
func uiKey(_ name: String, _ pressed: Bool) -> Bool {
    guard rtIsFn(UI.key) else { return false }
    if case .vBool(let taken) = RtGuard("a key", UI.key, [.vStr(name), .vBool(pressed)]) { return taken }
    return false
}

#if os(tvOS)
/// A finger's way over the remote's touch surface as the arrows it stands for (RootViewController.swiped): one as it has
/// gone far enough to be meant, another each time it goes that far again and a half, and one or two more where it left
/// the surface quickly, as tvOS's own focus goes on after a flick. All in shares of the surface, 1 being the whole of it.
struct RemoteSwipe {
    static let first = 0.14
    static let next = 0.21
    /// The speeds, in surfaces a second, above which lifting the finger goes on by one, and by two.
    static let flick = 4.0
    static let throwing = 8.0

    private var fromX = 0.0
    private var fromY = 0.0
    private var last = ""
    private var going = false

    mutating func begin() {
        fromX = 0
        fromY = 0
        last = ""
        going = true
    }

    /// Nothing more of this gesture is a swipe: the remote was pressed, or tvOS took it.
    mutating func stop() { going = false }

    private static func toward(_ x: Double, _ y: Double) -> String {
        abs(x) >= abs(y) ? (x < 0 ? "ArrowLeft" : "ArrowRight") : (y < 0 ? "ArrowUp" : "ArrowDown")
    }

    /// The finger now `x` across and `y` down of where it began: the arrows to press.
    mutating func moved(_ x: Double, _ y: Double) -> [String] {
        guard going else { return [] }
        var said: [String] = []
        while true {
            let dx = x - fromX
            let dy = y - fromY
            let way = RemoteSwipe.toward(dx, dy)
            let far = max(abs(dx), abs(dy))
            let step = way == last ? RemoteSwipe.next : RemoteSwipe.first
            if far < step { return said }
            said.append(way)
            last = way
            // (measured on along its way; across it, from here, so a slanting swipe does not turn as it goes on)
            if abs(dx) >= abs(dy) {
                fromX += dx < 0 ? -step : step
                fromY = y
            } else {
                fromY += dy < 0 ? -step : step
                fromX = x
            }
        }
    }

    /// The finger lifted at a speed of `x` across and `y` down a second: the arrows it goes on by.
    mutating func ended(_ x: Double, _ y: Double) -> [String] {
        defer { going = false }
        guard going, !last.isEmpty, RemoteSwipe.toward(x, y) == last else { return [] }
        let speed = max(abs(x), abs(y))
        return Array(repeating: last, count: speed >= RemoteSwipe.throwing ? 2 : speed >= RemoteSwipe.flick ? 1 : 0)
    }
}

/// Each of `keys` pressed and let go, as the remote's own arrows are.
func uiSwiped(_ keys: [String]) {
    for name in keys {
        _ = uiKey(name, true)
        _ = uiKey(name, false)
    }
}
#endif

/// What a view holds cut to its box, or not: by a view inside it where it has a shadow or a ring (Look).
func clipNode(_ node: V, _ on: Bool) {
    guard let n = view(node) as? NodeView else { view(node)?.clipsToBounds = on; return }
    if n.clips == on { return }
    n.clips = on
    if let look = n.look { look.changed() } else { n.clipsToBounds = on }
}

/// Clip a view to width by height (a scroll viewport).
func uiSetClip(_ node: V, _ width: V, _ height: V) -> V {
    clipNode(node, true)
    return .vNull
}

/// What a view holds shown past it again: `uiSetClip` undone.
func uiClearClip(_ node: V) -> V {
    clipNode(node, false)
    return .vNull
}

/// Whether a view and everything under it is drawn: what a scroll has out of sight costs nothing.
func uiSetVisible(_ node: V, _ visible: V) -> V {
    if case .vBool(let shown) = visible, let v = view(node) {
        v.isHidden = !shown
        if !shown { wordsHidden(v) }
    }
    return .vNull
}

func uiSetOpacity(_ node: V, _ opacity: V) -> V {
    view(node)?.alpha = CGFloat(dbl(opacity))
    return .vNull
}

/// A label that can draw an edge round its letters (TextView.textOutline): the words drawn twice, as a stroke in the
/// edge's colour and then filled in their own, so the edge is outside every letter rather than eating into it, as
/// Android's OutlinedText draws it. UIKit's text has a shadow and no outline; this is the outline.
///
/// Its words, face and colour are kept here as they are set and given to UIKit together, as it is next laid out, and it
/// is measured and placed then: UIKit works the whole label out again at each thing set, and a row's words being made
/// have some ten things set, which was half the time a long table took. What is asked of it before that is answered.
final class OutlinedLabel: UILabel, Looked {
    /// How its box looks (LooksRuntime.swift).
    var look: Look? = nil
    var edgeWidth: CGFloat = 0
    var edgeColor: UIColor = .clear
    /// What its letters are painted with in place of their colour (uiSetTextGradient).
    var inkWash: Wash? = nil { didSet { if !movable.isEmpty { restyle() } } }
    /// Extra space after each letter (`uiSetLetterSpacing`), each wrapped line this far below the last (0: the face's
    /// own), where its lines sit ("start", "center", "end") and which way its words run ("" the app's, "auto", "ltr",
    /// "rtl"), and whether it wraps at its width. Where any is not as it starts the words are attributed text, which a
    /// font or a colour set later is applied over, keeping them.
    var kern: CGFloat = 0 { didSet { restyle() } }
    var advance: CGFloat = 0 { didSet { restyle() } }
    var align = "start" { didSet { restyle() } }
    var direction = "" { didSet { restyle() } }
    var wraps = false { didSet { restyle() } }
    /// How many columns apart a tab's stops are (0: as the face has them), and a variable face's axes (axedFace).
    var tabColumns = 0 { didSet { restyle() } }
    var optical = ""
    var variations: [Int: Double] = [:]
    func axed(_ f: UIFont) -> UIFont { axedFace(f, optical, variations) }
    override var accessibilityHint: String? {
        get { describedHint(self, super.accessibilityHint) }
        set { super.accessibilityHint = newValue }
    }

    /// Where its letters are, worked out once something asks (WordsRuntime.swift); which of them are selected; what a
    /// link in them is followed by, and whether they have one; how far they are blurred, and the layer that shows that.
    var letters: Letters? = nil
    var lit: NSRange? = nil { didSet { if lit != oldValue { setNeedsDisplay() } } }
    var follow: V = .vNull
    private(set) var linked = false
    var hazed: CGFloat = 0 {
        didSet {
            if hazed == oldValue { return }
            setNeedsDisplay()
            if !movable.isEmpty && (hazed > 0) != (oldValue > 0) { restyle() }
        }
    }
    var haze: CALayer? = nil

    /// Its words in runs, each in a look of its own, where they are (uiSetRuns), and the pictures in them that have come.
    private(set) var runs: [WordRun] = []
    private var pictures: [String: UIImage] = [:]
    /// Of those, the ones that move, by their addresses; whether they are to now, and ever were; and the views that play
    /// them over their places (WordPicturesRuntime.swift).
    private(set) var movable: Set<String> = []
    var plays = false
    var played = false
    var movers: [PictureView] = []
    func give(_ made: [WordRun]) {
        runs = made
        linked = made.contains { !$0.href.isEmpty }
        words = made.map { $0.words }.joined()
        let lines = wraps ? 0 : uiLineCount(words ?? "")
        if numberOfLines != lines { numberOfLines = lines }
        for run in made where !run.picture.isEmpty && pictures[run.picture] == nil {
            let size = CGFloat(run.size > 0 ? run.size : Double(face.pointSize))
            let side = size * runPictureEm * UIScreen.main.scale * CGFloat(UI.scale)
            Pictures.want(run.picture, Double(side)) { [weak self] p in
                guard let self = self, let image = p?.image else { return }
                self.pictures[run.picture] = squared(image, side)
                if p?.frames != nil { self.movable.insert(run.picture) }
                self.restyle()
            }
        }
        restyle()
    }
    /// Words drawn in more than their one face and colour, or with tabs to stop, which are measured as UIKit draws them.
    private var styled: Bool { !runs.isEmpty || (tabColumns > 0 && (words ?? "").contains("\t")) }
    /// How wide they are on their own lines, whatever width the label has; nil for plain words.
    func styledWidth() -> Double? {
        guard styled else { return nil }
        let room = CGSize(width: CGFloat.greatestFiniteMagnitude, height: CGFloat.greatestFiniteMagnitude)
        return Double(drawn().boundingRect(with: room, options: [.usesLineFragmentOrigin], context: nil).width)
    }
    /// What UIKit is given to draw.
    private func drawn() -> NSAttributedString {
        var look: [NSAttributedString.Key: Any] = [.font: face, .foregroundColor: ink, .paragraphStyle: paragraph()]
        if kern != 0 { look[.kern] = kern }
        if runs.isEmpty { return NSAttributedString(string: words ?? "", attributes: look) }
        return styledWords(runs, look, face) { apart($0) ? nil : pictures[$0] }
    }

    private static let firstFace = UIFont.systemFont(ofSize: 32, weight: .semibold)
    private static let firstInk = uiColor("#1c1b1f")
    private var words: String?
    private var face = OutlinedLabel.firstFace
    private var ink = OutlinedLabel.firstInk
    /// What UIKit has yet to be given, and whether it is to be placed once it has been.
    private var wordsOwed = true
    private var faceOwed = true
    private var inkOwed = true
    private var placeOwed = false
    private var made = false
    private var size: CGSize?

    override var text: String? {
        get { made ? words : super.text }
        set { runs = []; linked = false; words = newValue; restyle() }
    }
    override var font: UIFont! {
        get { made ? face : super.font }
        set {
            guard made, let f = newValue else { super.font = newValue; return }
            face = f
            faceOwed = true
            changed()
        }
    }
    override var textColor: UIColor! {
        get { made && !drawing ? ink : super.textColor }
        set {
            guard made, !drawing, let c = newValue else { super.textColor = newValue; return }
            ink = c
            inkOwed = true
            setNeedsLayout()
        }
    }
    func restyle() {
        wordsOwed = true
        changed()
    }
    private func changed() {
        size = nil
        letters = nil
        if lit != nil { wordsTouched() }
        placeOwed = true
        setNeedsLayout()
    }
    /// Whether it waits to be given what was set, and so is placed then.
    func owes() -> Bool {
        if !wordsOwed && !faceOwed { return false }
        placeOwed = true
        return true
    }
    /// UIKit given what was set: the words, their face, colour and paragraph in one, where each apart had it work the
    /// label out again.
    func settle() {
        if !faceOwed && !wordsOwed {
            if !inkOwed { return }
            inkOwed = false
            // (one colour for all of a label's words would take the runs' own)
            if runs.isEmpty { super.textColor = ink } else { super.attributedText = drawn() }
            return
        }
        faceOwed = false
        inkOwed = false
        wordsOwed = false
        super.attributedText = drawn()
    }
    /// A line of one face, measured by itself: exactly what UIKit's label says of it (the simulator's compared over
    /// faces, sizes and words), in a fifth of the time and with nothing given to the label. nil for words some of which
    /// another face draws, whose line UIKit may make taller.
    private func line() -> CGSize? {
        guard numberOfLines == 1, kern == 0, advance == 0, !styled else { return nil }
        guard let words = words, !words.isEmpty else { return .zero }
        guard let width = lineWidth(words, face) else { return nil }
        let scale = UIScreen.main.scale
        return CGSize(width: (width * scale).rounded(.up) / scale, height: (face.lineHeight * scale).rounded(.up) / scale)
    }
    /// The size of its words, laid out as they are.
    var natural: CGSize {
        if let known = size { return known }
        if let s = line() {
            size = s
            return s
        }
        settle()
        let s = intrinsicContentSize
        size = s
        return s
    }
    /// Given what was set and placed with it, as it is before it is drawn.
    func ready() {
        settle()
        if placeOwed {
            placeOwed = false
            place(self, geo(self))
        }
    }
    /// Its letters made at the size the app is drawn at, where UIKit would make them at the screen's alone and have them
    /// enlarged.
    private func sharpen() {
        let sharp = UI.sharpness
        if contentScaleFactor != sharp {
            contentScaleFactor = sharp
            setNeedsDisplay()
        }
    }
    override func layoutSubviews() {
        ready()
        super.layoutSubviews()
        sharpen()
        look?.apply()
        placeMovers()
        if lit != nil, let l = letters, l.size != bounds.size { wordsTouched() }
    }

    override init(frame: CGRect) {
        super.init(frame: frame)
        made = true
    }
    /// The app's direction changes the side each label starts on: styled again where it has turned since this was.
    private var turns = UI.turns
    func turned() {
        if turns != UI.turns { turns = UI.turns; restyle() }
    }
    override func didMoveToWindow() {
        super.didMoveToWindow()
        sharpen()
        turned()
        if lit != nil { wordsTouched() }
    }
    required init?(coder: NSCoder) { super.init(coder: coder) }

    #if os(iOS)
    /// With links in its words it is no element itself but holds them: the paragraph, then each link, so VoiceOver
    /// reaches every one, and its rotor's Links with them.
    override var isAccessibilityElement: Bool {
        get { super.isAccessibilityElement && !linked }
        set { super.isAccessibilityElement = newValue }
    }
    override var accessibilityElements: [Any]? {
        get { linked ? wordElements(self) : super.accessibilityElements }
        set { super.accessibilityElements = newValue }
    }
    #endif

    /// The paragraphs of labels with no line height of their own, by side, breaking and direction: a few in all.
    private static var paragraphs: [Int: NSParagraphStyle] = [:]
    private func paragraph() -> NSParagraphStyle {
        let rtl = uiRightToLeft(direction, words ?? "")
        let side: NSTextAlignment = align == "center" ? .center : ((align == "end") != rtl ? .right : .left)
        let running: NSWritingDirection = rtl ? .rightToLeft : (direction.isEmpty ? .natural : .leftToRight)
        let key = (side.rawValue * 4 + running.rawValue + 1) * 2 + (wraps ? 1 : 0)
        if advance == 0, tabColumns == 0, let known = OutlinedLabel.paragraphs[key] { return known }
        let p = NSMutableParagraphStyle()
        p.alignment = side
        p.lineBreakMode = wraps ? .byWordWrapping : .byClipping
        p.baseWritingDirection = running
        if tabColumns > 0 {
            p.tabStops = []
            p.defaultTabInterval = (" " as NSString).size(withAttributes: [.font: face]).width * CGFloat(tabColumns)
        }
        if advance > 0 { p.minimumLineHeight = advance; p.maximumLineHeight = advance }
        else if tabColumns == 0 { OutlinedLabel.paragraphs[key] = p }
        return p
    }
    // the colour is swapped for the edge's while the stroke is drawn, and a label redraws itself whenever its colour
    // is set: that is held off for the one pass
    private var drawing = false

    override func setNeedsDisplay() { if !drawing { super.setNeedsDisplay() } }

    override func drawText(in rect: CGRect) {
        if hazed > 0 || haze != nil, hazeWords(self, { self.drawLetters(rect) }) { return }
        drawLetters(rect)
    }

    private func drawLetters(_ rect: CGRect) {
        guard let context = UIGraphicsGetCurrentContext() else { super.drawText(in: rect); return }
        look?.paint(context)
        paintUnderWords(self, context)
        guard let wash = inkWash else { drawWords(rect, context); return }
        // the words drawn apart, and the gradient over them only where they are
        context.saveGState()
        context.beginTransparencyLayer(auxiliaryInfo: nil)
        drawWords(rect, context)
        context.setBlendMode(.sourceIn)
        wash.draw(context, bounds.size)
        context.endTransparencyLayer()
        context.restoreGState()
    }

    private func drawWords(_ rect: CGRect, _ context: CGContext) {
        // (words in runs keep their own colours, which an edge drawn by another would take)
        guard edgeWidth > 0, runs.isEmpty else { super.drawText(in: rect); return }
        drawing = true
        let fill = textColor
        context.setLineWidth(edgeWidth * 2)
        context.setLineJoin(.round)
        context.setTextDrawingMode(.stroke)
        textColor = edgeColor
        super.drawText(in: rect)
        context.setTextDrawingMode(.fill)
        textColor = fill
        super.drawText(in: rect)
        drawing = false
    }
}

// MARK: - text entry

/// The `UITextContentType` for an `autocomplete` token (`Autofill.token`): what AutoFill offers for the field, and on
/// an Apple TV what a nearby iPhone is asked for. nil where UIKit names nothing.
func uiContentType(_ token: String) -> UITextContentType? {
    switch token {
    case "username": return .username
    case "current-password": return .password
    case "new-password": return .newPassword
    case "one-time-code", "one-time-code-text": return .oneTimeCode
    case "email": return .emailAddress
    case "tel": return .telephoneNumber
    case "url": return .URL
    case "name": return .name
    case "given-name": return .givenName
    case "additional-name": return .middleName
    case "family-name": return .familyName
    case "nickname": return .nickname
    case "organization": return .organizationName
    case "street-address": return .fullStreetAddress
    case "address-line1": return .streetAddressLine1
    case "address-line2": return .streetAddressLine2
    case "address-level2": return .addressCity
    case "address-level1": return .addressState
    case "postal-code": return .postalCode
    case "country": return .countryName
    case "cc-number": return .creditCardNumber
    default: return nil
    }
}

/// Platform.editText: new words from the platform's keyboard, in a dialog over the app with one text field. The field
/// says what it asks for (`textContentType`), so a sign-in offers AutoFill and the Continuity keyboard on a nearby
/// iPhone; Done hands its words to `done`, Cancel nothing.
func uiEditText(_ title: V, _ value: V, _ secure: V, _ autofill: V, _ done: V) -> V {
    var hidden = false
    if case .vBool(let s) = secure { hidden = s }
    let token = rtS(autofill)
    let alert = UIAlertController(title: rtS(title), message: nil, preferredStyle: .alert)
    alert.addTextField { field in
        field.text = rtS(value)
        field.isSecureTextEntry = hidden || token == "current-password" || token == "new-password"
        field.textContentType = uiContentType(token)
        switch token {
        case "email", "username": field.keyboardType = .emailAddress
        case "tel": field.keyboardType = .phonePad
        case "url": field.keyboardType = .URL
        case "one-time-code", "cc-number": field.keyboardType = .numberPad
        case "one-time-code-text": field.keyboardType = .asciiCapable
        default: break
        }
        if field.isSecureTextEntry || token == "email" || token == "username" || token == "url" ||
            token == "one-time-code-text" {
            field.autocapitalizationType = .none
            field.autocorrectionType = .no
        }
    }
    // `done` held for the collector while the dialog is up, and the dialog known to the drive (uiDriveRun) till then
    let held = RtHeld.hold(done)
    let pane = Panes.acting
    let submit: (Bool) -> Void = { taken in
        RtHeld.release(held)
        UI.editing = nil
        if taken { pane.within { RtGuard("a text dialog", done, [.vStr(alert.textFields?.first?.text ?? "")]) } }
    }
    alert.addAction(UIAlertAction(title: "Cancel", style: .cancel) { _ in submit(false) })
    let ok = UIAlertAction(title: "Done", style: .default) { _ in submit(true) }
    alert.addAction(ok)
    alert.preferredAction = ok
    UI.editing = (alert, submit)
    var top = UI.root.window?.rootViewController
    while let shown = top?.presentedViewController { top = shown }
    uiPressesOver()
    top?.present(alert, animated: true)
    return .vNull
}

// MARK: - store: documents kept between launches (everyui.store.Store)

/// A space's directory under the app's Caches: the one place a television app may keep files of its own, and one the
/// system empties when it wants the room back, which is what the store tells every reader to expect.
func uiStoreDir(_ space: V) -> URL {
    let caches = FileManager.default.urls(for: .cachesDirectory, in: .userDomainMask)[0]
    let dir = caches.appendingPathComponent("everyui-store").appendingPathComponent(uiStoreSafe(rtS(space)))
    try? FileManager.default.createDirectory(at: dir, withIntermediateDirectories: true)
    return dir
}

/// A name as a file name: letters, digits, `.` and `-` as they are, anything else `_` (the Roku and Android fold it
/// the same way).
func uiStoreSafe(_ name: String) -> String {
    String(name.map { (c: Character) -> Character in (c.isLetter || c.isNumber || c == "." || c == "-") ? c : "_" })
}

func uiStoreFile(_ space: V, _ key: V) -> URL {
    uiStoreDir(space).appendingPathComponent(uiStoreSafe(rtS(key)) + ".json")
}

/// The document under a key, or "" where there is none. One being written there (uiStoreKeep) is waited for.
func uiStoreGet(_ space: V, _ key: V) -> V {
    let file = uiStoreFile(space, key)
    return .vStr(Baton.apart { OffMain.store.sync { (try? String(contentsOf: file, encoding: .utf8)) ?? "" } })
}

func uiStoreDelete(_ space: V, _ key: V) -> V {
    let file = uiStoreFile(space, key)
    Baton.apart { OffMain.store.sync { _ = try? FileManager.default.removeItem(at: file) } }
    return .vNull
}

/// The keys a space holds, as the file names say them: a key folded by uiStoreSafe comes back folded.
func uiStoreKeys(_ space: V) -> V {
    let place = uiStoreDir(space).path
    let names = Baton.apart { OffMain.store.sync { (try? FileManager.default.contentsOfDirectory(atPath: place)) ?? [] } }
    return rtArr(names.filter { $0.hasSuffix(".json") }.map { (n: String) -> V in V.vStr(String(n.dropLast(5))) })
}

func uiStoreClear(_ space: V) -> V {
    OffMain.store.sync { _ = try? FileManager.default.removeItem(at: uiStoreDir(space)) }
    return .vNull
}

// MARK: - captions

/// The viewer's caption setting (Settings, Accessibility, Subtitles and Captioning) as MediaAccessibility has it:
/// "On" for Closed Captions and SDH (always on), "Automatic" (where the sound is not in the viewer's language), "Off"
/// (forced subtitles only).
func uiCaptionsMode() -> V {
    switch MACaptionAppearanceGetDisplayType(.user) {
    case .alwaysOn: return .vStr("On")
    case .automatic: return .vStr("Automatic")
    default: return .vStr("Off")
    }
}

/// The first of the languages the viewer prefers captions in, or "".
func uiCaptionsLanguage() -> V {
    let languages = MACaptionAppearanceCopySelectedLanguages(.user).takeRetainedValue() as NSArray
    return .vStr((languages.firstObject as? String) ?? "")
}

var uiCaptionObservers: [Int: NSObjectProtocol] = [:]
var uiCaptionNext = 0
var uiCaptionHeld: [Int: Int] = [:]   // each listener's closure, held for the collector (RtHeld)

/// `changed()` each time the viewer changes the setting, until uiCaptionsUnlisten(the id answered).
func uiCaptionsListen(_ changed: V) -> V {
    uiCaptionNext += 1
    let name = Notification.Name(kMACaptionAppearanceSettingsChangedNotification as String)
    uiCaptionObservers[uiCaptionNext] = NotificationCenter.default.addObserver(forName: name, object: nil, queue: .main) { _ in
        RtGuard("the caption settings", changed, [])
    }
    uiCaptionHeld[uiCaptionNext] = RtHeld.hold(changed)
    return .vInt(uiCaptionNext)
}

func uiCaptionsUnlisten(_ id: V) -> V {
    guard case .vInt(let key) = rtToInt(id), let observer = uiCaptionObservers.removeValue(forKey: key) else { return .vNull }
    NotificationCenter.default.removeObserver(observer)
    if let held = uiCaptionHeld.removeValue(forKey: key) { RtHeld.release(held) }
    return .vNull
}

// MARK: - a page of the web (everyui.component.WebView): a WKWebView on iOS; tvOS has no WebKit, so an empty box

#if os(iOS)

/// What a page posts through its bridge, handed to the page it came from. A handler of its own, holding the page
/// weakly: WebKit keeps a message handler as long as its controller, and the page holds the controller.
final class WebSaid: NSObject, WKScriptMessageHandler {
    weak var page: WebPage?
    init(_ page: WebPage) { self.page = page }
    func userContentController(_ controller: WKUserContentController, didReceive message: WKScriptMessage) {
        // only what the page's own frame says is heard, as on the web
        if message.frameInfo.isMainFrame { page?.said(message.body) }
    }
}

/// A sandboxed page's framing document and the app's own files for its frame (`everyui-page:`), answered here, never
/// fetched: `everyui-page://frame/<n>` the document, an iframe with the page's flags holding the page; and
/// `everyui-page://asset/<path>` a file of the bundle's, so a page of the app's own is framed with its own files and
/// reads no other. A Files.source is at `everyui-page://source-<token>/`, framed or not: answered to the page it was
/// given to alone, an origin of its own for each (PageSources, PagesRuntime.swift).
final class WebFramed: NSObject, WKURLSchemeHandler {
    static let scheme = "everyui-page"
    weak var page: WebPage?
    init(_ page: WebPage?) { self.page = page }
    func webView(_ webView: WKWebView, start task: WKURLSchemeTask) {
        guard let url = task.request.url, let page = page else {
            task.didFailWithError(NSError(domain: NSURLErrorDomain, code: NSURLErrorFileDoesNotExist))
            return
        }
        if let source = page.sourced, url.host == source.host {
            PageAnswer.file(task, source.file, source.mime)
            return
        }
        var data: Data? = nil
        var type = "text/html"
        if url.host == "frame" { data = page.frameDocument().data(using: .utf8) }
        else if url.host == "asset" {
            let path = String(url.path.dropFirst())
            let file = bundlePath(path)
            if !path.contains(".."), FileManager.default.fileExists(atPath: file) {
                data = FileManager.default.contents(atPath: file)
                type = webFileType(path)
            }
        }
        guard let body = data else {
            task.didFailWithError(NSError(domain: NSURLErrorDomain, code: NSURLErrorFileDoesNotExist))
            return
        }
        task.didReceive(URLResponse(url: url, mimeType: type, expectedContentLength: body.count, textEncodingName: "utf-8"))
        task.didReceive(body)
        task.didFinish()
    }
    func webView(_ webView: WKWebView, stop task: WKURLSchemeTask) { PageAnswer.stop(task) }
}

/// A file's type by its extension, for the frame of a sandboxed page of the app's own.
func webFileType(_ path: String) -> String {
    switch (path as NSString).pathExtension.lowercased() {
    case "html", "htm": return "text/html"
    case "js", "mjs": return "text/javascript"
    case "css": return "text/css"
    case "json": return "application/json"
    case "svg": return "image/svg+xml"
    case "png": return "image/png"
    case "jpg", "jpeg": return "image/jpeg"
    case "gif": return "image/gif"
    case "webp": return "image/webp"
    case "woff2": return "font/woff2"
    case "woff": return "font/woff"
    case "ttf": return "font/ttf"
    case "pdf": return "application/pdf"
    case "mp4": return "video/mp4"
    default: return "application/octet-stream"
    }
}

/// A page of the web: a WKWebView configured as Android's WebView is (`Nodes.web`): script and storage on, media
/// that plays inline and without a touch, on its ground behind the page (WebView's: the theme's until it has loaded,
/// then black) until the app makes it clear. Its load's end, of the one asked for last, reaches `loadedTo`. Its page
/// is lent `window.<bridge>.postMessage(string)`, which reaches `heard`; a reply to `ask` (`{everyui: "reply", session, id,
/// reply}`, this showing's session) reaches `replied` instead. A sandbox comes as near to an iframe's as WebKit lets it
/// after the view is made (`sandbox`).
final class WebPage: WKWebView, WKNavigationDelegate, WKUIDelegate {
    /// The one made ready by WebView.prewarm, for the next page to take.
    static var spare: WebPage? = nil
    /// The page of the window acting that the app gave the keyboard (uiWebFocus), while it has it.
    static var keyed: WebPage? {
        get { Panes.acting.page }
        set { Panes.acting.page = newValue }
    }
    /// Every page alive, whose handlers are roots of the collector (uiHooks) while it is.
    static let live = NSHashTable<WebPage>.weakObjects()
    /// The colour scheme ("light" or "dark") a sandboxed page's framing document is in: the theme's (uiWebScheme), as
    /// the web's app document declares it, so a page of the same scheme is drawn clear over it rather than on an opaque
    /// canvas of its own, as a browser draws a frame whose scheme is not its embedder's.
    static var scheme = "light"

    let content: WKUserContentController
    var bridge = ""
    var heard: V = .vNull
    var replied: V = .vNull
    /// Told as the page last shown has finished loading, whether it loaded or not (WebView.loaded; WebKit says no first
    /// paint), once for each load asked for (`awaiting`): a load replaced ends cancelled, and is not told.
    var loadedTo: V = .vNull
    var awaiting = false
    /// What the view is drawn on where it is not clear, and whether it is.
    var ground: UIColor = .black
    var clear = false
    /// This showing's: new as each source is set, so a reply from a page no longer showing is not this one's.
    var session = ""
    var source = ""
    /// The app's server, for a site-absolute source the bundle does not hold.
    var origin = ""
    /// What the app last asked to show, which a sandbox lets through whatever its scheme.
    var asked: URL? = nil
    /// The sandbox's flags, or nil for none; and whether a sandboxed page is heard all the same.
    var flags: Set<String>? = nil
    var hearing = false
    var released = false
    /// A sandboxed page's frame: what it shows (its source, or the bundle's file under `everyui-page://asset/`), and
    /// how many framing documents it has had.
    var framed = ""
    var frames = 0
    /// Told the page's address as each navigation of its top document commits (WebView.address), and asked of each
    /// address it is about to go to (WebView.stopAt): neither of a sandboxed page, whose top document is its framing one.
    var addressed: V = .vNull
    var stopAt: V = .vNull
    /// How many answers of the app's are being waited on (`takes`): the page is not let go of inside one.
    var asking = 0
    /// Whether the next decision is about the app's own load, which is not asked of; and whether a load is under way that
    /// has not committed, while the view's `url` may already be where it goes.
    var own = false
    var provisional = false
    var watching: NSKeyValueObservation? = nil
    /// What else is heard of it: its first paint, its frames, the keyboard, its downloads (PagesRuntime.swift).
    let also = PageHeard()
    /// The page shown in this one's place, filling it, where it is to be `fresh`: a configuration's data store is the
    /// view's for good, so one in a store of its own is a view of its own.
    var within: WebPage? = nil

    init(kept: Bool = true) {
        let content = WKUserContentController()
        let c = WKWebViewConfiguration()
        c.userContentController = content
        // (not kept: cookies, storage and cache in memory, this view's alone, gone with it)
        if !kept { c.websiteDataStore = .nonPersistent() }
        let serves = WebFramed(nil)
        c.setURLSchemeHandler(serves, forURLScheme: WebFramed.scheme)
        // an embed that waits for a touch, or plays only full screen, is a YouTube trailer that never plays in its box
        c.allowsInlineMediaPlayback = true
        c.mediaTypesRequiringUserActionForPlayback = []
        c.allowsPictureInPictureMediaPlayback = true
        self.content = content
        super.init(frame: .zero, configuration: c)
        WebPage.live.add(self)
        serves.page = self
        witness()
        navigationDelegate = self
        uiDelegate = self
        scrollView.contentInsetAdjustmentBehavior = .never
        scrollView.scrollsToTop = false   // TopScroll sends it there, where it is the screen's main one
        setClear(false)
        // what the page puts there without loading anything (pushState, a fragment): once the turn is over, when a load
        // begun has said so
        watching = observe(\.url, options: []) { page, _ in DispatchQueue.main.async { page.tellAddress() } }
    }

    /// The Files.source it shows, while that is held.
    var sourced: PageSource? { PageSources.at(source) }

    /// The page's address told, once it has committed: a page of the app's own (a file of the bundle's, a `data:`
    /// address, a Files.source) as the app gave it. Not the blank page a view was made ready with.
    func tellAddress() {
        if released || sandboxed || provisional || !rtIsFn(addressed) { return }
        guard let at = url else { return }
        let said = at.absoluteString
        if said == "about:blank" && source != said { return }
        let ours = at.scheme == "data" || (at.isFileURL && asked != nil && at.path == asked!.path) ||
            at.scheme == WebFramed.scheme
        RtGuardIn(self, "a web page's address", addressed, [.vStr(ours ? source : said)])
    }

    /// Whether the app takes the navigation to `to` (WebView.stopAt): true too where it could not answer, so nothing is
    /// sent by mistake.
    func takes(_ to: URL) -> Bool {
        asking += 1
        defer { asking -= 1 }
        if case .vBool(let taken) = RtGuardIn(self, "a web page's stopAt", stopAt, [.vStr(to.absoluteString)]) { return taken }
        return true
    }

    /// What `page` was given by the app, given to this one, which shows in its place.
    func takeOver(_ page: WebPage) {
        bridge = page.bridge
        heard = page.heard
        replied = page.replied
        loadedTo = page.loadedTo
        addressed = page.addressed
        stopAt = page.stopAt
        also.take(page.also)
        flags = page.flags
        hearing = page.hearing
        customUserAgent = page.customUserAgent
        ground = page.ground
        setClear(page.clear)
        lend()
        page.heard = .vNull
        page.replied = .vNull
        page.loadedTo = .vNull
        page.addressed = .vNull
        page.stopAt = .vNull
    }

    /// The page shown in a view of its own, in a data store of its own (`on`), or in this one again. Nothing is loaded in
    /// it here.
    func fresh(_ on: Bool) {
        if released || on == (within != nil) { return }
        if on {
            let page = WebPage(kept: false)
            page.takeOver(self)
            within = page
            stopLoading()
            if !source.isEmpty { load(URLRequest(url: URL(string: "about:blank")!)) }
            source = ""
            setClear(true)
            page.frame = bounds
            page.autoresizingMask = [.flexibleWidth, .flexibleHeight]
            addSubview(page)
        } else if let page = within {
            within = nil
            takeOver(page)
            page.release()
        }
    }

    required init?(coder: NSCoder) { nil }

    var sandboxed: Bool { flags != nil }
    /// Whether the page is lent the bridge and heard: unsandboxed, or sandboxed and heard all the same.
    var lent: Bool { !sandboxed || hearing }
    func allows(_ flag: String) -> Bool { flags.map { $0.contains(flag) } ?? true }

    /// The bridge on the page's window from the loads after this, or taken off it.
    func lend() {
        content.removeAllUserScripts()
        content.removeScriptMessageHandler(forName: bridge)
        if !released { witnessScripts() }
        if bridge.isEmpty || !lent || released { return }
        content.add(WebSaid(self), name: bridge)
        let name = webJson(bridge)
        // and what the page posts to its parent (itself, here) heard through it too, as the web hears a framed page:
        // everyui.component.WebViewParent's script, which this follows word for word
        let script = "window[\(name)] = { postMessage: function (m) { " +
            "window.webkit.messageHandlers[\(name)].postMessage(String(m)); } };" +
            "(function () { var w = window, post = w.postMessage; if (w.parent !== w || post.everyuiHeard) return; " +
            "w.postMessage = function (m) { var b = w[\(name)]; " +
            "if (b && !(m && m.everyui === 'ask')) { try { b.postMessage(typeof m === 'string' ? m : JSON.stringify(m)); } " +
            "catch (e) {} } return post.apply(w, arguments); }; w.postMessage.everyuiHeard = true; })();"
        content.addUserScript(WKUserScript(source: script, injectionTime: .atDocumentStart, forMainFrameOnly: true))
    }

    func setClear(_ clear: Bool) {
        self.clear = clear
        paint()
    }

    func setGround(_ ground: UIColor) {
        self.ground = ground
        paint()
    }

    func paint() {
        let under: UIColor = clear ? .clear : ground
        isOpaque = false
        backgroundColor = under
        scrollView.backgroundColor = under
        underPageBackgroundColor = under
    }

    /// The load asked for last told ended, once.
    func ended() {
        if !awaiting { return }
        awaiting = false
        if rtIsFn(loadedTo) { RtGuardIn(self, "a web page", loadedTo, []) }
    }

    /// Show `url`: a path the app's bundle holds is that file; a site-absolute one it does not, the app's server's
    /// (`origin`) where it has one; anything else as it is.
    func show(_ url: String, _ origin: String) {
        source = url.trimmingCharacters(in: .whitespaces)
        session = String(Int.random(in: 0..<Int(1.0e12)), radix: 36)
        navigate(origin)
    }

    func navigate(_ origin: String) {
        self.origin = origin
        if source.isEmpty || released { return }
        awaiting = true
        own = true
        provisional = true
        // sandboxed: framed, as the web frames it (`frameDocument`): the page an origin of its own without
        // "allow-same-origin", its address's cookies and storage out of its reach, and reading no file but its own
        if sandboxed {
            framed = frameSource()
            frames += 1
            let host = URL(string: WebFramed.scheme + "://frame/" + String(frames))!
            asked = host
            load(URLRequest(url: host))
            return
        }
        // bytes of the app's own: by the app's scheme, never as a file, which could read others beside it
        if let held = sourced, let at = URL(string: sourceAddress(held)) {
            asked = at
            load(URLRequest(url: at))
            return
        }
        if URL(string: source)?.scheme == nil {
            let path = String(source.prefix { $0 != "?" && $0 != "#" })
            let file = bundlePath(path)
            if !path.isEmpty, FileManager.default.fileExists(atPath: file), let root = Bundle.main.resourceURL {
                let at = URL(fileURLWithPath: file)
                asked = at
                loadFileURL(at, allowingReadAccessTo: root)
                return
            }
        }
        var at = source
        if source.hasPrefix("//") { at = "https:" + source }
        else if source.hasPrefix("/") && !origin.isEmpty {
            at = (origin.hasSuffix("/") ? String(origin.dropLast()) : origin) + source
        }
        guard let u = URL(string: at) else { provisional = false; print("[ui] web: a source that is not an address"); return }
        asked = u
        load(URLRequest(url: u))
    }

    /// Where a page reads a Files.source: its own host, and the fragment or the query the app put after its address.
    func sourceAddress(_ held: PageSource) -> String {
        WebFramed.scheme + "://" + held.host + "/" + String(source.drop { $0 != "?" && $0 != "#" })
    }

    /// What a sandboxed page's frame shows: a path the bundle holds as its file under `everyui-page://asset/`; a
    /// Files.source at its own host; a site-absolute path the bundle does not hold, the app's server's; anything else as
    /// it is.
    func frameSource() -> String {
        if let held = sourced { return sourceAddress(held) }
        if URL(string: source)?.scheme == nil {
            let path = String(source.prefix { $0 != "?" && $0 != "#" })
            if !path.isEmpty, FileManager.default.fileExists(atPath: bundlePath(path)) {
                return WebFramed.scheme + "://asset/" + (source.hasPrefix("/") ? String(source.dropFirst()) : source)
            }
            if source.hasPrefix("/") && !origin.isEmpty {
                return (origin.hasSuffix("/") ? String(origin.dropLast()) : origin) + source
            }
        }
        if source.hasPrefix("//") { return "https:" + source }
        return source
    }

    /// The document a sandboxed page is framed in: the iframe with its flags, filling it; and where the page is heard,
    /// what it posts to its parent handed to the bridge (lent to this document alone), and an ask posted to this
    /// document handed on to the page.
    func frameDocument() -> String {
        func attr(_ s: String) -> String {
            s.replacingOccurrences(of: "&", with: "&amp;").replacingOccurrences(of: "\"", with: "&quot;")
                .replacingOccurrences(of: "<", with: "&lt;")
        }
        let allowed = (flags ?? []).sorted().joined(separator: " ")
        let listen = !hearing ? "" : "<script>(function () { var w = window, b = w[" + webJson(bridge) + "]; " +
            "function page() { var f = document.querySelector('iframe'); return f ? f.contentWindow : null; } " +
            "w.addEventListener('message', function (e) { var d = e.data; " +
            "if (e.source === w) { if (d && d.everyui === 'ask' && page()) page().postMessage(d, '*'); return; } " +
            "if (!page() || e.source !== page() || !b) return; " +
            "b.postMessage(typeof d === 'string' ? d : JSON.stringify(d)); }); })();</script>"
        // (in the theme's colour scheme, WebPage.scheme; built in parts, for the type checker)
        let scheme = WebPage.scheme
        let head = "<!doctype html><html><head><meta charset=\"utf-8\"><meta name=\"referrer\" content=\"no-referrer\">" +
            "<meta name=\"viewport\" content=\"width=device-width, initial-scale=1\">"
        return head + "<style>html,body{margin:0;width:100%;height:100%;overflow:hidden;background:transparent}" +
            "iframe{display:block;border:0;width:100%;height:100%;color-scheme:" + scheme + "}</style>" +
            listen + "</head><body><iframe sandbox=\"" + attr(allowed) + "\" allow=\"autoplay; encrypted-media; fullscreen\" " +
            "src=\"" + attr(framed) + "\"></iframe></body></html>"
    }

    /// The theme's colour scheme put on the framing document shown (the theme changed since it was made, or as it came):
    /// its iframe's `color-scheme` (the element's, not the root's, as on Qt and Android, whose Chromium paints a
    /// top-level document saying `dark` on its dark base whatever the view's background). Unsandboxed, the page is its
    /// own document and nothing is put on it.
    func declareScheme() {
        if !sandboxed || released || source.isEmpty { return }
        evaluateJavaScript("(function (s) { var f = document.querySelector('iframe'); if (f) f.style.colorScheme = s; })(" +
            webJson(WebPage.scheme) + ")", completionHandler: nil)
    }

    /// A sandboxed page's frame sent to `url` (a new window it opened, the top it navigated), sandboxed as it was.
    func reframe(_ url: URL) {
        if !sandboxed || released { return }
        source = url.absoluteString
        navigate(origin)
    }

    /// Sandboxed with `allowed` (nil: not at all), and the page loaded again where it shows one.
    func sandbox(_ allowed: Set<String>?) {
        if allowed == flags { return }
        flags = allowed
        lend()
        navigate(origin)
    }

    func hear(_ on: Bool) {
        if on == hearing { return }
        hearing = on
        if sandboxed {
            lend()
            navigate(origin)
        }
    }

    func said(_ body: Any) {
        if released { return }
        let message = webText(body)
        if message.hasPrefix("{\"everyui\":\"reply\"") {
            if let data = message.data(using: .utf8),
               let reply = (try? JSONSerialization.jsonObject(with: data)) as? [String: Any] {
                if reply["session"] as? String == session, let id = reply["id"] as? Int {
                    RtGuardIn(self, "a web page", replied, [.vInt(id), .vStr(reply["reply"].map(webText) ?? "")])
                }
                return
            }
        }
        RtGuardIn(self, "a web page", heard, [.vStr(message)])
    }

    /// Heard no more, its page stopped and left on about:blank, and taken off the screen: the app is done with it.
    /// A hardware keyboard's keys given to the page, its view the first to answer them, and a sandboxed page's frame
    /// focused in its framing document. WebKit puts the keyboard on the screen up only for a field touched in the page.
    func takeKeys() {
        if released || window == nil || !becomeFirstResponder() { return }
        Panes.of(self).page = self
        if sandboxed {
            evaluateJavaScript("(function () { var f = document.querySelector('iframe'); if (f) f.focus(); })()",
                               completionHandler: nil)
        }
        keysLooked()
    }

    /// The keys the app gave a page the root's controller's again, or a field's that has the keyboard by now.
    static func keysBack() {
        guard let page = keyed else { return }
        keyed = nil
        defer { page.keysLooked() }
        if FieldBox.editingNow == nil, !richHasKeys() { _ = UI.root?.window?.rootViewController?.becomeFirstResponder() }
    }

    /// Whether it is in the window acting and has the keys there.
    var keyedHere: Bool { answersKeys && Panes.of(self) === Panes.acting }

    /// A touch on `view`, the app's to hear: outside the page that has the keys, given them or touched, it takes them
    /// back, as a browser's page does from its frame.
    static func touched(_ view: UIView?) {
        guard let page = keyed ?? live.allObjects.first(where: { $0.keyedHere }), view?.isDescendant(of: page) != true
        else { return }
        keyed = page
        keysBack()
    }

    func release() {
        if released { return }
        Panes.of(self).within { if WebPage.keyed === self { WebPage.keysBack() } }
        released = true
        loadedTo = .vNull
        heard = .vNull
        replied = .vNull
        addressed = .vNull
        stopAt = .vNull
        also.end()
        watching?.invalidate()
        watching = nil
        within?.release()
        within = nil
        // (let go of by the app as it answered `stopAt`: the engine has its answer first)
        if asking > 0 { DispatchQueue.main.async { self.letGo() } } else { letGo() }
    }

    func letGo() {
        stopLoading()
        load(URLRequest(url: URL(string: "about:blank")!))
        content.removeAllUserScripts()
        content.removeAllScriptMessageHandlers()
        navigationDelegate = nil
        uiDelegate = nil
        removeFromSuperview()
    }

    // script by "allow-scripts"; sandboxed, a form posted is refused without "allow-forms", and a link anywhere but a
    // page goes nowhere, as Android's SandboxClient has it
    func webView(_ webView: WKWebView, decidePolicyFor action: WKNavigationAction, preferences: WKWebpagePreferences,
                 decisionHandler: @escaping (WKNavigationActionPolicy, WKWebpagePreferences) -> Void) {
        // (framed, a sandboxed page's script is its frame's sandbox's to allow, as a browser's)
        preferences.allowsContentJavaScript = sandboxed || allows("allow-scripts")
        // a link to keep rather than go to (`download`), which goes nowhere
        if action.shouldPerformDownload, let what = action.request.url {
            decisionHandler(downloads(what, nil) ? .download : .cancel, preferences)
            return
        }
        if sandboxed {
            let url = action.request.url
            let scheme = url?.scheme?.lowercased() ?? ""
            let pages = ["http", "https", "about", "data", "blob"]
            if action.targetFrame?.isMainFrame != false {
                // the view goes only to its framing document; the page taking the top is shown in its frame
                if url != asked {
                    if let to = url, pages.contains(scheme) { DispatchQueue.main.async { self.reframe(to) } }
                    decisionHandler(.cancel, preferences)
                    return
                }
            } else if !pages.contains(scheme) && !(scheme == WebFramed.scheme && servesFrame(url?.host)) {
                decisionHandler(.cancel, preferences)
                return
            }
        } else if let target = action.targetFrame, target.isMainFrame, let to = action.request.url {
            // the top document's: asked of the app, a redirect's every hop and a scheme of an app's own too, but for the
            // load the app asked for itself. (A new window has no frame yet: it is asked of as it takes the page's place)
            let ours = own && action.navigationType == .other
            own = false
            if !ours && rtIsFn(stopAt) && takes(to) {
                decisionHandler(.cancel, preferences)
                return
            }
        }
        decisionHandler(.allow, preferences)
    }

    /// Whether a frame of the page may be at `host` of the app's own scheme: the bundle's files, or the source it shows.
    func servesFrame(_ host: String?) -> Bool { host == "asset" || (host != nil && host == sourced?.host) }

    // a new window (window.open, target="_blank") replaces the page, as on Android; sandboxed, only with "allow-popups"
    func webView(_ webView: WKWebView, createWebViewWith configuration: WKWebViewConfiguration,
                 for action: WKNavigationAction, windowFeatures: WKWindowFeatures) -> WKWebView? {
        if allows("allow-popups") {
            // (sandboxed, shown in its frame, sandboxed still; the frame's sandbox refuses it without "allow-popups")
            if sandboxed, let to = action.request.url { reframe(to) } else { load(action.request) }
        }
        return nil
    }

    func webView(_ webView: WKWebView, didStartProvisionalNavigation navigation: WKNavigation!) { provisional = true }

    func webView(_ webView: WKWebView, didCommit navigation: WKNavigation!) {
        provisional = false
        tellAddress()
    }

    func webView(_ webView: WKWebView, didFailProvisionalNavigation navigation: WKNavigation!, withError error: Error) {
        provisional = false
        failed(error)
    }

    func webView(_ webView: WKWebView, didFail navigation: WKNavigation!, withError error: Error) { failed(error) }

    // the page loaded (sandboxed: its framing document, and the page in its frame with it): told, and the theme's colour
    // scheme put on the framing document, where the theme changed as it came
    func webView(_ webView: WKWebView, didFinish navigation: WKNavigation!) {
        declareScheme()
        ended()
    }

    func failed(_ error: Error) {
        let e = error as NSError
        if e.domain == NSURLErrorDomain && e.code == NSURLErrorCancelled { return }
        // what came is a download, or the app took the navigation: nothing more is coming, and nothing failed
        if e.domain == "WebKitErrorDomain" && e.code == 102 { ended(); return }
        print("[ui] web: \(place()) did not load: \(e.localizedDescription)")
        ended()
    }

    // iOS ends a page's process to have its memory back, which leaves the view blank: the page is shown again
    func webViewWebContentProcessDidTerminate(_ webView: WKWebView) {
        print("[ui] web: the page's process ended; showing \(place()) again")
        navigate(origin)
    }

    /// Where the page is from, for the log: its address's scheme and host alone, as the rest may hold a one-time code.
    func place() -> String {
        guard let u = URL(string: source), let scheme = u.scheme else { return "a page of the app's own" }
        return scheme + ":" + (u.host.map { "//" + $0 } ?? "")
    }
}

/// A string as a JSON string, for script.
func webJson(_ s: String) -> String {
    guard let data = try? JSONSerialization.data(withJSONObject: [s]), let a = String(data: data, encoding: .utf8)
    else { return "\"\"" }
    return String(a.dropFirst().dropLast())
}

/// What a page said as a string: a string as it is, anything else as its JSON.
func webText(_ body: Any) -> String {
    if let s = body as? String { return s }
    if JSONSerialization.isValidJSONObject(body), let data = try? JSONSerialization.data(withJSONObject: body),
       let s = String(data: data, encoding: .utf8) { return s }
    return "\(body)"
}

/// The page a node shows: the one in its view's place where it is to be fresh, else its view.
func webPage(_ node: V) -> WebPage? {
    let page = view(node) as? WebPage
    return page?.within ?? page
}

func uiWebViews() -> V { .vBool(true) }

/// Each live page's handlers, roots of the collector (uiHooks).
func uiWebRoots() -> [V] {
    WebPage.live.allObjects.flatMap { [$0.heard, $0.replied, $0.loadedTo, $0.addressed, $0.stopAt] + $0.also.roots }
}

/// A view made ready, with its page process started, for the next WebView to take (WebView.prewarm).
func uiWebPrewarm() -> V {
    if WebPage.spare == nil {
        let began = CACurrentMediaTime()
        let page = WebPage()
        page.load(URLRequest(url: URL(string: "about:blank")!))
        WebPage.spare = page
        print("[ui] web: warmed, a view made in \(Int((CACurrentMediaTime() - began) * 1000.0)) ms")
    }
    return .vNull
}

func uiWeb(_ bridge: V) -> V {
    let page = WebPage.spare ?? WebPage()
    WebPage.spare = nil
    page.bridge = rtS(bridge)
    page.lend()
    place(page, Geo())
    return rtView(page)
}

func uiWebLoad(_ node: V, _ url: V, _ origin: V) -> V { webPage(node)?.show(rtS(url), rtS(origin)); return .vNull }

func uiWebAgent(_ node: V, _ agent: V) -> V {
    let a = rtS(agent).trimmingCharacters(in: .whitespaces)
    webPage(node)?.customUserAgent = a.isEmpty ? nil : a
    return .vNull
}

/// Sandboxed (`on`) with `flags`, comma-separated, allowed.
func uiWebSandbox(_ node: V, _ on: V, _ flags: V) -> V {
    let allowed = rtB(on) ? Set(rtS(flags).split(separator: ",").map { String($0) }) : nil
    webPage(node)?.sandbox(allowed)
    return .vNull
}

func uiWebHearSandboxed(_ node: V, _ on: V) -> V { webPage(node)?.hear(rtB(on)); return .vNull }

func uiWebClear(_ node: V, _ clear: V) -> V { webPage(node)?.setClear(rtB(clear)); return .vNull }

func uiWebGround(_ node: V, _ colour: V) -> V { webPage(node)?.setGround(uiColor(rtS(colour))); return .vNull }

func uiWebOnLoaded(_ node: V, _ f: V) -> V { if let p = webPage(node), !p.released { p.loadedTo = f }; return .vNull }

func uiWebOnAddress(_ node: V, _ f: V) -> V { if let p = webPage(node), !p.released { p.addressed = f }; return .vNull }

func uiWebStopAt(_ node: V, _ on: V, _ f: V) -> V {
    if let p = webPage(node), !p.released { p.stopAt = rtB(on) ? f : .vNull }
    return .vNull
}

func uiWebFresh(_ node: V, _ on: V) -> V { (view(node) as? WebPage)?.fresh(rtB(on)); return .vNull }

/// The page given the keyboard (`on`), or the app again where it was given (WebView.focusPage).
func uiWebFocus(_ node: V, _ on: V) -> V {
    if let page = webPage(node) {
        Panes.of(page).within {
            if rtB(on) { page.takeKeys() } else if WebPage.keyed === page { WebPage.keysBack() }
        }
    }
    return .vNull
}

/// Whether a page has the keys, given them by the app or touched, or an embed's guest.
func webHasKeys() -> Bool {
    WebPage.keyed != nil || WebPage.live.allObjects.contains { $0.keyedHere } || !GuestKeys.name().isEmpty
}

/// The colour scheme sandboxed pages' framing documents are in ("dark", else "light"), put on each shown now.
func uiWebScheme(_ scheme: V) -> V {
    let now = rtS(scheme) == "dark" ? "dark" : "light"
    if now == WebPage.scheme { return .vNull }
    WebPage.scheme = now
    for page in WebPage.live.allObjects { page.declareScheme() }
    return .vNull
}

/// Script run in the page, where it is not sandboxed.
func uiWebRun(_ node: V, _ script: V) -> V {
    if let page = webPage(node), !page.sandboxed, !page.released {
        page.evaluateJavaScript(rtS(script), completionHandler: nil)
    }
    return .vNull
}

/// `{everyui: "ask", session, id, request}` posted to the page; false where it is not heard or shows nothing.
func uiWebAsk(_ node: V, _ id: V, _ request: V) -> V {
    guard let page = webPage(node), page.lent, !page.released, !page.session.isEmpty else { return .vBool(false) }
    let message: [String: Any] = [
        "everyui": "ask", "session": page.session, "id": Int(dbl(id)), "request": rtS(request)]
    guard let data = try? JSONSerialization.data(withJSONObject: message),
          let json = String(data: data, encoding: .utf8) else { return .vBool(false) }
    page.evaluateJavaScript("window.postMessage(" + json + ", '*')", completionHandler: nil)
    return .vBool(true)
}

func uiWebOnMessage(_ node: V, _ f: V) -> V { if let p = webPage(node), !p.released { p.heard = f }; return .vNull }

func uiWebOnReply(_ node: V, _ f: V) -> V { if let p = webPage(node), !p.released { p.replied = f }; return .vNull }

func uiWebRelease(_ node: V) -> V { (view(node) as? WebPage)?.release(); return .vNull }

#else

// tvOS: WebKit is not public here, so nothing of it is referenced or linked, and a page is an empty box
func uiWebViews() -> V { .vBool(false) }
func uiWebRoots() -> [V] { [] }
func uiWebPrewarm() -> V { .vNull }
func uiWeb(_ bridge: V) -> V { uiContainer() }
func uiWebLoad(_ node: V, _ url: V, _ origin: V) -> V { .vNull }
func uiWebAgent(_ node: V, _ agent: V) -> V { .vNull }
func uiWebSandbox(_ node: V, _ on: V, _ flags: V) -> V { .vNull }
func uiWebHearSandboxed(_ node: V, _ on: V) -> V { .vNull }
func uiWebClear(_ node: V, _ clear: V) -> V { .vNull }
func uiWebGround(_ node: V, _ colour: V) -> V { .vNull }
func uiWebOnLoaded(_ node: V, _ f: V) -> V { .vNull }
func uiWebOnAddress(_ node: V, _ f: V) -> V { .vNull }
func uiWebStopAt(_ node: V, _ on: V, _ f: V) -> V { .vNull }
func uiWebFresh(_ node: V, _ on: V) -> V { .vNull }
func uiWebFocus(_ node: V, _ on: V) -> V { .vNull }
func webHasKeys() -> Bool { false }
func uiWebScheme(_ scheme: V) -> V { .vNull }
func uiWebRun(_ node: V, _ script: V) -> V { .vNull }
func uiWebAsk(_ node: V, _ id: V, _ request: V) -> V { .vBool(false) }
func uiWebOnMessage(_ node: V, _ f: V) -> V { .vNull }
func uiWebOnReply(_ node: V, _ f: V) -> V { .vNull }
func uiWebRelease(_ node: V) -> V { .vNull }

#endif

// MARK: - fields: the platform's own text fields on an iPhone or an iPad (Nodes.input, Nodes.textArea)

#if os(iOS)

/// A field's one line: a UITextField whose pastes are put to the app before they land (FieldBox.pasted).
final class FieldLine: UITextField {
    weak var box: FieldBox?

    /// What labels and describes it on the screen, where it has no name of its own (uiSetLabelledBy, uiSetDescribedBy).
    override var accessibilityLabel: String? {
        get {
            let given = super.accessibilityLabel ?? ""
            return given.isEmpty ? labelledWords(box) ?? super.accessibilityLabel : given
        }
        set { super.accessibilityLabel = newValue }
    }
    override var accessibilityHint: String? {
        get { describedHint(box, super.accessibilityHint) }
        set { super.accessibilityHint = newValue }
    }

    override func paste(_ sender: Any?) {
        if box?.pasted() != true { super.paste(sender) }
    }

    /// Paste offered for a pasteboard of pictures alone too, where the app takes them (`InputView.pastedFiles`).
    override func canPerformAction(_ action: Selector, withSender sender: Any?) -> Bool {
        if action == #selector(UIResponderStandardEditActions.paste(_:)), box?.takesPictures() == true { return true }
        return super.canPerformAction(action, withSender: sender)
    }
}

/// A box of lines: a UITextView, its pastes put to the app as a line's are.
final class FieldLines: UITextView {
    weak var box: FieldBox?

    /// What labels and describes it on the screen, where it has no name of its own (uiSetLabelledBy, uiSetDescribedBy).
    override var accessibilityLabel: String? {
        get {
            let given = super.accessibilityLabel ?? ""
            return given.isEmpty ? labelledWords(box) ?? super.accessibilityLabel : given
        }
        set { super.accessibilityLabel = newValue }
    }
    override var accessibilityHint: String? {
        get { describedHint(box, super.accessibilityHint) }
        set { super.accessibilityHint = newValue }
    }

    override func paste(_ sender: Any?) {
        if box?.pasted() != true { super.paste(sender) }
    }

    override func canPerformAction(_ action: Selector, withSender sender: Any?) -> Bool {
        if action == #selector(UIResponderStandardEditActions.paste(_:)), box?.takesPictures() == true { return true }
        return super.canPerformAction(action, withSender: sender)
    }
}

/// A field of the platform's own, as Android's FieldView is: a UITextField (`line`) or, for a box of lines, a UITextView
/// (`lines`), filling a view EveryUI places and sizes, with no edge, ground or inset of its own (the app's component
/// draws its box). Its touches are its own only while it has the keyboard (`focus`), which the app gives it (a tap on
/// the component round it, its `focusInput`): until then a tap or a drag on it goes through to the root's controller
/// and the app (uiTouch), so a scroll it is in takes a drag that starts on it. What the person does in it is told to the
/// program's hooks: each edit's words (typing, a paste, an input method's marked text), the keyboard taken and gone, the
/// return key, what is chosen, a box's words' height; a paste is put to the app before it lands.
final class FieldBox: UIView, Looked, UITextFieldDelegate, UITextViewDelegate {
    /// How its box looks (LooksRuntime.swift).
    var look: Look? = nil
    /// Every field, held weakly: the collector's roots (uiFieldRoots), the app's direction (uiSetDirection).
    static let live = NSHashTable<FieldBox>.weakObjects()
    /// The field the keyboard of the window acting is in, if it is one of these.
    static var editingNow: FieldBox? { Panes.acting.field }

    let line: FieldLine?
    let lines: FieldLines?
    /// A box of lines' words while it is empty (a UITextView has no placeholder of its own).
    let hintLabel = UILabel()
    /// The program's hooks: each edit's words, the keyboard taken, the keyboard gone, the return key, what is chosen, a
    /// box's words' height, a paste's words, whether a paste's pictures are wanted, and the pictures.
    var valued: V = .vNull
    var focusHeard: V = .vNull
    var done: V = .vNull
    var acted: V = .vNull
    var chose: V = .vNull
    var measured: V = .vNull
    var pasting: V = .vNull
    var wantsPictures: V = .vNull
    var pictures: V = .vNull
    /// Whether it has the keyboard, or is being given it.
    var editing = false
    var readOnly = false
    var selectsAll = false
    /// Made to hide what is typed (`Nodes.input(secure)`): a hint dropped never shows it, as on the web.
    let madeSecret: Bool
    var align = "start"
    var direction = ""
    /// How many columns apart a tab's stops are (0: as the system has them), and a variable face's axes (axedFace).
    var tabColumns = 0
    var optical = ""
    var variations: [Int: Double] = [:]
    var placeholder = ""
    /// The words' height last told, and the selection.
    var wordsTall = -1.0
    var toldFrom = -1
    var toldTo = -1
    /// The caret's line's height, read with its top (caretTop).
    var caretTall = 0.0

    init(secure: Bool, multiline: Bool) {
        madeSecret = secure
        if multiline {
            let t = FieldLines(frame: .zero, textContainer: nil)
            t.backgroundColor = .clear
            t.textContainerInset = .zero
            t.textContainer.lineFragmentPadding = 0
            t.isScrollEnabled = true
            // (a tap on the status bar is the app's scroll's: TopScroll)
            t.scrollsToTop = false
            t.font = UIFont.systemFont(ofSize: 16)
            t.textColor = uiColor("#1c1b1f")
            t.autocapitalizationType = .sentences
            t.autocorrectionType = .default
            line = nil
            lines = t
        } else {
            let f = FieldLine(frame: .zero)
            f.borderStyle = .none
            f.backgroundColor = .clear
            f.contentVerticalAlignment = .center
            f.font = UIFont.systemFont(ofSize: 16)
            f.textColor = uiColor("#1c1b1f")
            f.returnKeyType = .done
            f.isSecureTextEntry = secure
            f.autocapitalizationType = secure ? .none : .sentences
            f.autocorrectionType = secure ? .no : .default
            line = f
            lines = nil
        }
        super.init(frame: .zero)
        clipsToBounds = false
        if let f = line {
            f.box = self
            f.delegate = self
            f.addTarget(self, action: #selector(edited), for: .editingChanged)
        }
        if let t = lines {
            t.box = self
            t.delegate = self
        }
        editor.isUserInteractionEnabled = false
        addSubview(editor)
        if lines != nil {
            hintLabel.numberOfLines = 0
            hintLabel.isUserInteractionEnabled = false
            hintLabel.isHidden = true
            hintLabel.isAccessibilityElement = false
            addSubview(hintLabel)
        }
        FieldBox.live.add(self)
        FieldKeyboard.watch()
        restyle()
    }

    required init?(coder: NSCoder) { return nil }

    /// The view that is the field, and its text input.
    var editor: UIView {
        if let f = line { return f }
        if let t = lines { return t }
        return self
    }
    var input: (UIView & UITextInput)? {
        if let f = line { return f }
        return lines
    }
    var words: String { line?.text ?? lines?.text ?? "" }
    var face: UIFont { line?.font ?? lines?.font ?? UIFont.systemFont(ofSize: 16) }
    var ink: UIColor { line?.textColor ?? lines?.textColor ?? .black }

    override func layoutSubviews() {
        super.layoutSubviews()
        look?.apply()
        editor.frame = bounds
        if lines != nil {
            let room = hintLabel.sizeThatFits(CGSize(width: bounds.width, height: .greatestFiniteMagnitude))
            hintLabel.frame = CGRect(x: 0, y: 0, width: bounds.width, height: min(bounds.height, room.height))
            // its width may have changed, and its lines with it: told once the layout is done
            DispatchQueue.main.async { [weak self] in self?.measure() }
        }
    }

    /// Its words set by the app, the caret after them; not while an input method composes words that are already these,
    /// which setting them again would end (marked text).
    func setWords(_ s: String) {
        if let i = input, i.markedTextRange != nil, s == words { return }
        if let f = line { f.text = s } else { lines?.text = s }
        if direction == "auto" { restyle() } else { giveTabs() }
        hintLabel.isHidden = placeholder.isEmpty || !s.isEmpty
        measure()
        choseNow()
    }

    /// Where its lines sit and which way its words run (OutlinedLabel's rule: "start", "center", "end"; "" the app's,
    /// "auto" their own first letter's, "ltr", "rtl"), its caret's side with them, and its placeholder in its words'
    /// colour, fainter.
    func restyle() {
        let rtl = uiRightToLeft(direction, words)
        let side: NSTextAlignment = align == "center" ? .center : ((align == "end") != rtl ? .right : .left)
        line?.textAlignment = side
        lines?.textAlignment = side
        hintLabel.textAlignment = side
        editor.semanticContentAttribute = rtl ? .forceRightToLeft : .forceLeftToRight
        let faint = ink.withAlphaComponent(0.45)
        if let f = line {
            f.attributedPlaceholder = placeholder.isEmpty ? nil :
                NSAttributedString(string: placeholder, attributes: [.foregroundColor: faint, .font: face])
        }
        hintLabel.text = placeholder
        hintLabel.font = face
        hintLabel.textColor = faint
        hintLabel.isHidden = placeholder.isEmpty || !words.isEmpty
        giveTabs()
    }

    func setFace(_ asked: UIFont) {
        let f = axedFace(asked, optical, variations)
        line?.font = f
        lines?.font = f
        restyle()
        measure()
    }

    func setInk(_ c: UIColor) {
        line?.textColor = c
        lines?.textColor = c
        restyle()
    }

    // ---- what the person does in it, told to the app ----

    @objc func edited() { changed() }

    func textViewDidChange(_ t: UITextView) { changed() }

    /// An edit: its words to the app, its direction and placeholder with them, a box's height.
    func changed() {
        Composing.heard(markedLength())
        if direction == "auto" { restyle() }
        hintLabel.isHidden = placeholder.isEmpty || !words.isEmpty
        if rtIsFn(valued) { RtGuardIn(self, "a field's words", valued, [.vStr(words)]) }
        measure()
    }

    func textFieldDidChangeSelection(_ f: UITextField) { choseNow() }

    func textViewDidChangeSelection(_ t: UITextView) { choseNow() }

    /// What is chosen, told where it changed.
    func choseNow() {
        guard rtIsFn(chose) else { return }
        let (from, to) = selection()
        if from == toldFrom && to == toldTo { return }
        toldFrom = from
        toldTo = to
        RtGuardIn(self, "a field's selection", chose, [.vInt(from), .vInt(to)])
    }

    func textFieldDidBeginEditing(_ f: UITextField) { began() }

    func textViewDidBeginEditing(_ t: UITextView) { began() }

    func textFieldDidEndEditing(_ f: UITextField) { ended() }

    func textViewDidEndEditing(_ t: UITextView) { ended() }

    /// The keyboard taken: its touches its own, all of it chosen where it asks (`selectsAll`), and the app told.
    func began() {
        editing = true
        editor.isUserInteractionEnabled = true
        Panes.of(self).field = self
        if selectsAll { DispatchQueue.main.async { [weak self] in self?.select(0, Int.max) } }
        if rtIsFn(focusHeard) { RtGuardIn(self, "a field's focus", focusHeard, []) }
    }

    /// The keyboard gone: its touches the app's again, the app told, and a hardware keyboard's presses the root's
    /// controller's again (the first responder they come to), unless another field, or a page, has the keyboard now.
    func ended() {
        editing = false
        editor.isUserInteractionEnabled = false
        // (one taken off the screen with the keyboard in it is in no window by now)
        let pane = Panes.all.first { $0.field === self } ?? Panes.of(self)
        if pane.field === self { pane.field = nil }
        if rtIsFn(done) { pane.within { RtGuard("a field's keyboard", done, []) } }
        DispatchQueue.main.async {
            pane.within { if FieldBox.editingNow == nil, !webHasKeys(), !richHasKeys() { pane.takeKeys() } }
        }
    }

    /// The return key of a field of one line, as every platform has it (`everyui.text.ReturnKey`, CONSUMING.md "Return
    /// in a field of one line"), and as Android's action key is (`RenderNode.acting`): where the app hears it
    /// (`onInputAction`), the keyboard's end (`onInputDone`; with the keyboard on the screen, the keyboard put away
    /// too) and then its action; else Enter, pressed and let go, as a keyboard's (a TextInput's return key: submitted,
    /// or the focus moved on for "next"), and then, with the keyboard on the screen, the keyboard put away where the
    /// field still has it and the app's key hook left Enter to it. A return key saying Send (`action` "send") leaves
    /// the field typed in, its keyboard up, and is heard as the action alone. Never a line break. An input method
    /// composing words takes Return itself to finish them, and this is not asked.
    func textFieldShouldReturn(_ f: UITextField) -> Bool { Panes.of(self).within { returned(f) } }

    private func returned(_ f: UITextField) -> Bool {
        // the keyboard on the screen, not a keyboard of keys (an iPad's, whose Return keeps the field typed in)
        var soft = true
        if #available(iOS 14.0, tvOS 14.0, *) { soft = GCKeyboard.coalesced == nil }
        let ends = f.returnKeyType != .send
        if rtIsFn(acted) {
            // put away, the keyboard's end is heard as it goes (ended); a keyboard of keys' Return is the end told, as
            // Android's Enter key is
            if soft && ends && editor.isFirstResponder { focus(false) }
            else if (!soft || ends) && rtIsFn(done) { RtGuard("a field's return key", done, []) }
            RtGuard("a field's return key", acted, [])
        } else {
            let taken = uiKey("Enter", true)
            _ = uiKey("Enter", false)
            // a key the app took for itself (a completion chosen, a row editor's commit, a press) leaves the keyboard
            // to it
            if !taken && soft && ends && editing && editor.isFirstResponder { focus(false) }
        }
        return false
    }

    /// Nothing typed into a read-only field.
    func textField(_ f: UITextField, shouldChangeCharactersIn range: NSRange, replacementString s: String) -> Bool {
        !readOnly
    }

    // ---- what the app does to it ----

    /// The keyboard given to it, or taken away: its touches its own only while it has it. Given before it is in a
    /// window (put on the screen in the same turn), it takes it on the next.
    func focus(_ on: Bool) {
        if on {
            editing = true
            editor.isUserInteractionEnabled = true
            if editor.isFirstResponder { return }
            if editor.window != nil { _ = editor.becomeFirstResponder() }
            else {
                DispatchQueue.main.async { [weak self] in
                    if let s = self, s.editing, !s.editor.isFirstResponder { _ = s.editor.becomeFirstResponder() }
                }
            }
        } else {
            editing = false
            // (not under a finger: the keyboard going moves what is over it, and the tap that took the focus from the field
            // was then of whatever had come under it, so a row chosen with the keyboard up took two)
            Touch.afterwards { [weak self] in
                guard let s = self, !s.editing else { return }
                if s.editor.isFirstResponder { _ = s.editor.resignFirstResponder() }
                // (and no sooner: UIKit takes the keyboard from a field that hears no touch)
                s.editor.isUserInteractionEnabled = false
            }
        }
    }

    /// Where what is chosen starts and ends, in UTF-16 units (a Scala string's): the end of its words where nothing is.
    func selection() -> (Int, Int) {
        guard let i = input, let r = i.selectedTextRange else {
            let n = words.utf16.count
            return (n, n)
        }
        return (i.offset(from: i.beginningOfDocument, to: r.start), i.offset(from: i.beginningOfDocument, to: r.end))
    }

    /// `a` to `b` chosen, each kept within its words.
    func select(_ a: Int, _ b: Int) {
        guard let i = input else { return }
        let n = words.utf16.count
        let from = max(0, min(min(a, b), n)), to = max(0, min(max(a, b), n))
        guard let p = i.position(from: i.beginningOfDocument, offset: from),
              let q = i.position(from: i.beginningOfDocument, offset: to) else { return }
        i.selectedTextRange = i.textRange(from: p, to: q)
        choseNow()
    }

    /// `a` to `b` replaced by `with` as typed (UIKit's undo takes it back), the caret after them, told as an edit.
    func replace(_ a: Int, _ b: Int, _ with: String) {
        select(a, b)
        insert(with)
    }

    /// `s` in place of what is chosen, as typed, told as an edit.
    func insert(_ s: String) {
        guard let i = input, let r = i.selectedTextRange else { return }
        i.replace(r, withText: s)
        changed()
        choseNow()
    }

    /// Whether a paste's pictures go to the app now: it takes them (`InputView.pastedFiles`) and the pasteboard has some.
    func takesPictures() -> Bool {
        guard !readOnly, rtIsFn(wantsPictures), rtIsFn(pictures) else { return false }
        return rtB(RtGuardIn(self, "a paste", wantsPictures, [])) && UIPasteboard.general.hasImages
    }

    /// A paste (the edit menu's Paste, a keyboard's Cmd+V), before it lands: its pictures handed to the app where it
    /// takes them, each as a PNG; its words put to the app (`pasting`), and landing as they are, not at all ("N"), or as
    /// other words ("T"). Whether it was dealt with here; else UIKit pastes as ever. A read-only field takes none.
    func pasted() -> Bool {
        if readOnly { return true }
        let board = UIPasteboard.general
        var gave = false
        if takesPictures() {
            for picture in board.images ?? [] {
                guard let png = picture.pngData() else { continue }
                RtGuardIn(self, "a paste", pictures, [.vStr("image/png"), rtArr(png.map { V.vInt(Int(Int8(bitPattern: $0))) })])
                gave = true
            }
        }
        let said = board.hasStrings ? (board.string ?? "") : ""
        if said.isEmpty { return gave }
        let answer = rtIsFn(pasting) ? rtS(RtGuardIn(self, "a paste", pasting, [.vStr(said)])) : "I"
        if answer.hasPrefix("N") { return true }
        if answer.hasPrefix("T") {
            insert(String(answer.dropFirst()))
            return true
        }
        if gave {
            insert(said)
            return true
        }
        return false
    }

    /// Read-only: chosen and copied, never typed into, and no keyboard brought up for it; or a field again.
    func setReadOnly(_ on: Bool) {
        readOnly = on
        lines?.isEditable = !on && (line?.isEnabled ?? true)
        if let f = line {
            f.inputView = on ? UIView(frame: .zero) : nil
            if f.isFirstResponder { f.reloadInputViews() }
        }
    }

    /// Out of use, or in use again: one out of use gives the keyboard up.
    func setEnabled(_ on: Bool) {
        line?.isEnabled = on
        lines?.isEditable = on && !readOnly
        lines?.isSelectable = on
        if !on { focus(false) }
    }

    /// What it asks for, by its `autocomplete` token: its `textContentType` (AutoFill: the Keychain's passwords, a new
    /// one suggested, a code from Messages), its keyboard (an email address's, a web address's, a phone's, a number
    /// pad), a password's words hidden, and capitals and corrections as Android's `prose` has them: sentences
    /// capitalised and corrections offered, names and addresses by word, and none of either (nor smart quotes and
    /// dashes) for a sign-in, an address, a code, digits, or text meant as it is typed (`literal`).
    func hint(_ token: String, _ literal: Bool, _ numeric: Bool) {
        let password = token == "current-password" || token == "new-password"
        var keyboard: UIKeyboardType = .default
        switch token {
        case "email", "username": keyboard = .emailAddress
        case "tel": keyboard = .phonePad
        case "url": keyboard = .URL
        case "one-time-code", "cc-number", "cc-csc": keyboard = .numberPad
        case "one-time-code-text": keyboard = .asciiCapable
        default: break
        }
        if numeric { keyboard = .numberPad }
        let typedAsIs = literal || numeric || password || madeSecret || ["email", "username", "url", "tel",
            "one-time-code", "one-time-code-text", "cc-number", "cc-csc"].contains(token)
        let byWord = ["name", "given-name", "additional-name", "family-name", "nickname", "cc-name", "organization",
            "street-address", "address-line1", "address-line2", "address-level1", "address-level2", "country"]
            .contains(token)
        let capitals: UITextAutocapitalizationType = typedAsIs ? .none : (byWord ? .words : .sentences)
        let corrections: UITextAutocorrectionType = typedAsIs ? .no : .default
        let spelling: UITextSpellCheckingType = typedAsIs ? .no : .default
        let smart = literal || typedAsIs
        let content = token == "off" ? nil : uiContentType(token)
        if let f = line {
            f.keyboardType = keyboard
            f.autocapitalizationType = capitals
            f.autocorrectionType = corrections
            f.spellCheckingType = spelling
            f.smartQuotesType = smart ? .no : .default
            f.smartDashesType = smart ? .no : .default
            f.smartInsertDeleteType = smart ? .no : .default
            f.textContentType = content
            if password || madeSecret { f.isSecureTextEntry = true }
            if f.isFirstResponder { f.reloadInputViews() }
        }
        if let t = lines {
            t.keyboardType = keyboard
            t.autocapitalizationType = capitals
            t.autocorrectionType = corrections
            t.spellCheckingType = spelling
            t.smartQuotesType = smart ? .no : .default
            t.smartDashesType = smart ? .no : .default
            t.smartInsertDeleteType = smart ? .no : .default
            t.textContentType = content
            if t.isFirstResponder { t.reloadInputViews() }
        }
    }

    /// What the return key of a field of one line says.
    func action(_ named: String) {
        guard let f = line else { return }
        var key: UIReturnKeyType = .done
        switch named {
        case "search": key = .search
        case "next": key = .next
        case "go": key = .go
        case "send": key = .send
        default: key = .done
        }
        f.returnKeyType = key
        if f.isFirstResponder { f.reloadInputViews() }
    }

    /// A box of lines' words' height as it lays them out at its width, told where it changed.
    func measure() {
        guard let t = lines, rtIsFn(measured), bounds.width > 0 else { return }
        let tall = Double(t.sizeThatFits(CGSize(width: bounds.width, height: .greatestFiniteMagnitude)).height
            .rounded(.up))
        if tall == wordsTall { return }
        wordsTall = tall
        RtGuardIn(self, "a field's height", measured, [.vDbl(tall)])
    }

    /// A box of lines' caret: the top of its line in the box as it shows, its words scrolled to it first where `show`;
    /// its line's height kept for caretTall. 0 for a field of one line, or with no caret.
    func caretTop(_ show: Bool) -> Double {
        caretTall = 0
        guard let t = lines, let r = t.selectedTextRange else { return 0 }
        if show {
            t.layoutIfNeeded()
            t.scrollRangeToVisible(t.selectedRange)
        }
        let at = t.caretRect(for: r.end)
        if at.isNull || at.isInfinite { return 0 }
        caretTall = Double(at.height)
        return Double(at.minY - t.contentOffset.y)
    }

    /// How many UTF-16 units an input method has marked (words it is composing), 0 for none.
    func markedLength() -> Int {
        guard let i = input, let r = i.markedTextRange else { return 0 }
        return i.offset(from: r.start, to: r.end)
    }
}

/// The keyboard on the screen: how much of each window's root it covers from the root's foot, in its points, read as it comes,
/// goes and changes height, and the app told (uiResized: `Platform.screenHeight` less it, so the app is laid out above
/// it and a scroll brings the field typed in back into sight). A keyboard that floats (an iPad's undocked or split one)
/// does not reach the window's foot, and covers nothing the app moves for. Watched from the first field made.
enum FieldKeyboard {
    static var watching = false

    static func watch() {
        if watching { return }
        watching = true
        let centre = NotificationCenter.default
        _ = centre.addObserver(forName: UIResponder.keyboardWillChangeFrameNotification, object: nil, queue: .main) {
            note in FieldKeyboard.moved(note, false)
        }
        _ = centre.addObserver(forName: UIResponder.keyboardWillHideNotification, object: nil, queue: .main) {
            note in FieldKeyboard.moved(note, true)
        }
    }

    static func moved(_ note: Notification, _ hiding: Bool) {
        for pane in Panes.all { moved(pane, note, hiding) }
    }

    private static func moved(_ pane: Pane, _ note: Notification, _ hiding: Bool) {
        var now: CGFloat = 0
        if !hiding, UI.viewport == nil, let root = pane.root, let window = root.window,
           let end = (note.userInfo?[UIResponder.keyboardFrameEndUserInfoKey] as? NSValue)?.cgRectValue {
            let keys = window.convert(end, from: window.screen.coordinateSpace)
            let frame = root.convert(root.bounds, to: window)
            if keys.height > 0 && keys.maxY >= window.bounds.maxY - 1 && keys.minX < frame.maxX && keys.maxX > frame.minX {
                now = max(0, frame.maxY - keys.minY)
            }
        }
        if abs(now - pane.covered) < 0.5 { return }
        pane.covered = now
        pane.changed()
    }
}

func fieldBox(_ node: V) -> FieldBox? { view(node) as? FieldBox }

/// The program's hooks every field holds, roots of the collector while it lives.
func uiFieldRoots() -> [V] {
    FieldBox.live.allObjects.flatMap { f in
        [f.valued, f.focusHeard, f.done, f.acted, f.chose, f.measured, f.pasting, f.wantsPictures, f.pictures]
    }
}

func uiField(_ secure: V, _ multiline: V) -> V {
    let f = FieldBox(secure: rtB(secure), multiline: rtB(multiline))
    place(f, Geo())
    return rtView(f)
}
func uiFieldFocus(_ node: V, _ on: V) -> V { fieldBox(node)?.focus(rtB(on)); return .vNull }
func uiFieldPlaceholder(_ node: V, _ text: V) -> V {
    if let f = fieldBox(node) {
        f.placeholder = rtS(text)
        f.restyle()
    }
    return .vNull
}
func uiFieldHint(_ node: V, _ token: V, _ literal: V, _ numeric: V) -> V {
    fieldBox(node)?.hint(rtS(token), rtB(literal), rtB(numeric))
    return .vNull
}
func uiFieldAction(_ node: V, _ action: V) -> V { fieldBox(node)?.action(rtS(action)); return .vNull }
func uiFieldReadOnly(_ node: V, _ on: V) -> V { fieldBox(node)?.setReadOnly(rtB(on)); return .vNull }
func uiFieldEnabled(_ node: V, _ on: V) -> V { fieldBox(node)?.setEnabled(rtB(on)); return .vNull }
func uiFieldSelectOnFocus(_ node: V, _ on: V) -> V { fieldBox(node)?.selectsAll = rtB(on); return .vNull }
func uiFieldSelection(_ node: V, _ end: V) -> V {
    guard let f = fieldBox(node) else { return .vInt(0) }
    let (from, to) = f.selection()
    return .vInt(rtB(end) ? to : from)
}
func uiFieldSelect(_ node: V, _ start: V, _ end: V) -> V {
    fieldBox(node)?.select(Int(dbl(start)), Int(dbl(end)))
    return .vNull
}
func uiFieldReplace(_ node: V, _ start: V, _ end: V, _ words: V) -> V {
    fieldBox(node)?.replace(Int(dbl(start)), Int(dbl(end)), rtS(words))
    return .vNull
}
func uiFieldCaretTop(_ node: V, _ show: V) -> V { .vDbl(fieldBox(node)?.caretTop(rtB(show)) ?? 0) }
func uiFieldCaretHeight(_ node: V) -> V { .vDbl(fieldBox(node)?.caretTall ?? 0) }
func uiFieldScrolled(_ node: V, _ across: V) -> V {
    guard let t = fieldBox(node)?.lines else { return .vDbl(0) }
    return .vDbl(Double(rtB(across) ? t.contentOffset.x : t.contentOffset.y))
}
func uiFieldOnValue(_ node: V, _ f: V) -> V { fieldBox(node)?.valued = f; return .vNull }
func uiFieldOnFocus(_ node: V, _ f: V) -> V { fieldBox(node)?.focusHeard = f; return .vNull }
func uiFieldOnDone(_ node: V, _ f: V) -> V { fieldBox(node)?.done = f; return .vNull }
func uiFieldOnAction(_ node: V, _ f: V) -> V { fieldBox(node)?.acted = f; return .vNull }
func uiFieldOnSelection(_ node: V, _ f: V) -> V { fieldBox(node)?.chose = f; return .vNull }
func uiFieldOnHeight(_ node: V, _ f: V) -> V {
    if let b = fieldBox(node) {
        b.measured = f
        b.wordsTall = -1
        b.measure()
    }
    return .vNull
}
func uiFieldOnPaste(_ node: V, _ f: V) -> V { fieldBox(node)?.pasting = f; return .vNull }
func uiFieldOnPasteFiles(_ node: V, _ wanted: V, _ f: V) -> V {
    if let b = fieldBox(node) {
        b.wantsPictures = wanted
        b.pictures = f
    }
    return .vNull
}
func uiKeyboardHeight() -> V { .vDbl(Double(Panes.acting.covered)) }

// what the label functions do for a field (uiGetText, uiSetText, the face, the colour, the side its lines sit on)

/// A field's words, or nil for anything else.
func fieldText(_ v: UIView?) -> String? { (v as? FieldBox)?.words }
/// Its words set, where it is a field.
func fieldSetText(_ v: UIView?, _ s: String) -> Bool {
    guard let f = v as? FieldBox else { return false }
    f.setWords(s)
    return true
}
/// Its face changed (`change` from the face it has), where it is a field.
func fieldFont(_ v: UIView?, _ change: (UIFont) -> UIFont) -> Bool {
    guard let f = v as? FieldBox else { return false }
    f.setFace(change(f.face))
    return true
}
func fieldColor(_ v: UIView?, _ c: UIColor) -> Bool {
    guard let f = v as? FieldBox else { return false }
    f.setInk(c)
    return true
}
func fieldAlign(_ v: UIView?, _ align: String, _ direction: String) -> Bool {
    guard let f = v as? FieldBox else { return false }
    f.align = align
    f.direction = direction
    f.restyle()
    return true
}
/// Extra space after each letter of a field of one line (UIKit's kern on its words); a box of lines keeps its face's.
func fieldKern(_ v: UIView?, _ px: Double) -> Bool {
    guard let f = v as? FieldBox else { return false }
    f.line?.defaultTextAttributes[.kern] = px
    return true
}
/// A field's words' width at `size` points of its face, as a label's is measured.
func fieldWidth(_ v: UIView?, _ size: Double) -> Double? {
    guard let f = v as? FieldBox else { return nil }
    return Double((f.words as NSString).size(withAttributes: [.font: f.face.withSize(size)]).width)
}
/// The view VoiceOver reads for a node's: a field's own UITextField or UITextView, which it reads as a field; a rich
/// editor's too.
func fieldEditor(_ v: UIView?) -> UIView? { (v as? FieldBox)?.editor ?? richEditor(v) }
/// Every field's side again, as the app's direction changes.
func fieldsRestyle() {
    for f in FieldBox.live.allObjects { f.restyle() }
    richRestyle()
}
/// Whether `v` is a field not being typed in, whose touches are the app's (pointerHit passes it by).
func fieldIdle(_ v: UIView) -> Bool { (v as? FieldBox).map { !$0.editing } ?? false }
/// Whether a single-line field has the keyboard: its return key is its own (textFieldShouldReturn), so a keyboard's
/// Return pressed there is not the app's Enter as well.
func fieldTakesReturn() -> Bool { FieldBox.editingNow?.line != nil }
/// Words typed into the field the keyboard is in, as its keyboard types (the drive's `type`); whether there was one.
func fieldType(_ s: String) -> Bool {
    if richType(s) { return true }
    guard let f = FieldBox.editingNow, let i = f.input else { return false }
    i.insertText(s)
    f.changed()
    f.choseNow()
    return true
}
/// Words an input method composes (marked text, as a Japanese or Chinese keyboard's are before they are chosen) in the
/// field the keyboard is in, or (nil) the words composed finished; how many are marked after, -1 with no field.
func fieldMark(_ s: String?) -> Int {
    if let marked = richMark(s) { return marked }
    guard let f = FieldBox.editingNow, let i = f.input else { return -1 }
    if let s = s { i.setMarkedText(s, selectedRange: NSRange(location: s.utf16.count, length: 0)) }
    else { i.unmarkText() }
    f.changed()
    f.choseNow()
    return f.markedLength()
}

#else

// tvOS: no field of its own (Platform.nativeInput is false): a field is a label there, and these are never asked of
// one; they make an empty view and do nothing
func uiFieldRoots() -> [V] { [] }
func uiField(_ secure: V, _ multiline: V) -> V { uiContainer() }
func uiFieldFocus(_ node: V, _ on: V) -> V { .vNull }
func uiFieldPlaceholder(_ node: V, _ text: V) -> V { .vNull }
func uiFieldHint(_ node: V, _ token: V, _ literal: V, _ numeric: V) -> V { .vNull }
func uiFieldAction(_ node: V, _ action: V) -> V { .vNull }
func uiFieldReadOnly(_ node: V, _ on: V) -> V { .vNull }
func uiFieldEnabled(_ node: V, _ on: V) -> V { .vNull }
func uiFieldSelectOnFocus(_ node: V, _ on: V) -> V { .vNull }
func uiFieldSelection(_ node: V, _ end: V) -> V { .vInt(0) }
func uiFieldSelect(_ node: V, _ start: V, _ end: V) -> V { .vNull }
func uiFieldReplace(_ node: V, _ start: V, _ end: V, _ words: V) -> V { .vNull }
func uiFieldCaretTop(_ node: V, _ show: V) -> V { .vDbl(0) }
func uiFieldCaretHeight(_ node: V) -> V { .vDbl(0) }
func uiFieldScrolled(_ node: V, _ across: V) -> V { .vDbl(0) }
func uiFieldOnValue(_ node: V, _ f: V) -> V { .vNull }
func uiFieldOnFocus(_ node: V, _ f: V) -> V { .vNull }
func uiFieldOnDone(_ node: V, _ f: V) -> V { .vNull }
func uiFieldOnAction(_ node: V, _ f: V) -> V { .vNull }
func uiFieldOnSelection(_ node: V, _ f: V) -> V { .vNull }
func uiFieldOnHeight(_ node: V, _ f: V) -> V { .vNull }
func uiFieldOnPaste(_ node: V, _ f: V) -> V { .vNull }
func uiFieldOnPasteFiles(_ node: V, _ wanted: V, _ f: V) -> V { .vNull }
func uiKeyboardHeight() -> V { .vDbl(0) }
func fieldText(_ v: UIView?) -> String? { nil }
func fieldSetText(_ v: UIView?, _ s: String) -> Bool { false }
func fieldFont(_ v: UIView?, _ change: (UIFont) -> UIFont) -> Bool { false }
func fieldColor(_ v: UIView?, _ c: UIColor) -> Bool { false }
func fieldAlign(_ v: UIView?, _ align: String, _ direction: String) -> Bool { false }
func fieldKern(_ v: UIView?, _ px: Double) -> Bool { false }
func fieldWidth(_ v: UIView?, _ size: Double) -> Double? { nil }
func fieldEditor(_ v: UIView?) -> UIView? { nil }
func fieldsRestyle() {}
func fieldIdle(_ v: UIView) -> Bool { false }
func fieldTakesReturn() -> Bool { false }
func fieldType(_ s: String) -> Bool { false }
func fieldMark(_ s: String?) -> Int { -1 }

#endif

// MARK: - lifecycle

var uiLifecycleObservers: [NSObjectProtocol] = []

/// `away()` when the application resigns active (another app opened over it, the TV's home screen or app switcher,
/// the device going to sleep) or goes into the background, and `resumed()` when it is active again, on the main
/// queue; the Scala side (Presence) tells each once. Heard from the first call; a later one changes nothing. Where the
/// app's windows are scenes each has its own comings and goings, and this is not asked for (WindowScene).
func uiOnLifecycle(_ resumed: V, _ away: V) -> V {
    if !uiLifecycleObservers.isEmpty { return .vNull }
    _ = RtHeld.hold(resumed)   // held for the collector for good, as the observers are
    _ = RtHeld.hold(away)
    let centre = NotificationCenter.default
    for name in [UIApplication.willResignActiveNotification, UIApplication.didEnterBackgroundNotification] {
        uiLifecycleObservers.append(centre.addObserver(forName: name, object: nil, queue: .main) { _ in
            RtGuard("the lifecycle", away, [])
        })
    }
    uiLifecycleObservers.append(centre.addObserver(forName: UIApplication.didBecomeActiveNotification, object: nil,
                                                   queue: .main) { _ in
        RtGuard("the lifecycle", resumed, [])
    })
    return .vNull
}

var uiMemoryObservers: [NSObjectProtocol] = []

/// `warned()` on the main queue each time the system warns the app that memory is short (UIApplication's
/// didReceiveMemoryWarningNotification: the app is next to be ended for it); the Scala side tells it as a critical
/// pressure (everyui.perf.MemoryPressures). Heard from the first call; a later one changes nothing.
func uiOnMemoryWarning(_ warned: V) -> V {
    if !uiMemoryObservers.isEmpty { return .vNull }
    _ = RtHeld.hold(warned)   // held for the collector for good, as the observer is
    uiMemoryObservers.append(NotificationCenter.default.addObserver(
        forName: UIApplication.didReceiveMemoryWarningNotification, object: nil, queue: .main) { _ in
        RtGuard("the memory warning", warned, [])
    })
    return .vNull
}

// MARK: - the device: which it is, what it has, and what the app's bundle says of itself

/// What the app is running on, as UIKit's idiom has it: "tv" (an Apple TV), "phone", "pad", "mac" (an iPad app on a
/// Mac), "vision", or "car". One emitted app serves them all, so this is asked as it runs.
func uiIdiom() -> V {
    #if os(tvOS)
    return .vStr("tv")
    #else
    switch UIDevice.current.userInterfaceIdiom {
    case .tv: return .vStr("tv")
    case .pad: return .vStr("pad")
    case .mac: return .vStr("mac")
    case .carPlay: return .vStr("car")
    case .vision: return .vStr("vision")
    default: return .vStr("phone")
    }
    #endif
}

/// What the device calls itself (UIDevice's name: "iPhone", "iPad", "Apple TV", the owner's own name for it where the
/// system lets an app read that), else its model.
func uiDeviceName() -> V {
    let name = UIDevice.current.name.trimmingCharacters(in: .whitespaces)
    return .vStr(name.isEmpty ? UIDevice.current.model : name)
}

/// The system's version, as UIDevice has it ("26.0").
func uiOsVersion() -> V {
    return .vStr(UIDevice.current.systemVersion)
}

/// The hardware's own name for itself ("iPhone18,1", "AppleTV14,1"): on the simulator the device it stands for.
func uiDeviceModel() -> V {
    if let simulated = ProcessInfo.processInfo.environment["SIMULATOR_MODEL_IDENTIFIER"] { return .vStr(simulated) }
    var info = utsname()
    uname(&info)
    let machine = withUnsafeBytes(of: &info.machine) { raw in
        String(decoding: raw.prefix { $0 != 0 }, as: UTF8.self)
    }
    return .vStr(machine.isEmpty ? UIDevice.current.model : machine)
}

/// The build's number (CFBundleVersion, Android's versionCode: its first whole number, 0 where it has none) and its
/// release (CFBundleShortVersionString, Android's versionName), as AppleApp.version wrote them into the Info.plist.
func uiAppVersion() -> V {
    let build = Bundle.main.object(forInfoDictionaryKey: "CFBundleVersion") as? String ?? ""
    return .vInt(Int(build.prefix { $0.isNumber }) ?? 0)
}
func uiAppVersionName() -> V {
    .vStr(Bundle.main.object(forInfoDictionaryKey: "CFBundleShortVersionString") as? String ?? "")
}

/// The language the person reads, first of those they prefer, as a BCP 47 tag ("en-US", "pt-BR").
func uiLanguage() -> V { .vStr(Locale.preferredLanguages.first ?? "en") }

/// The system's light or dark ("light", "dark"), the screen's (an app's own Info.plist style does not change it), and
/// `f` told each as it changes (RootViewController's traits).
func uiColorScheme() -> V {
    .vStr(UIScreen.main.traitCollection.userInterfaceStyle == .dark ? "dark" : "light")
}
func uiOnColorScheme(_ f: V) -> V {
    UI.schemes.append(f)
    return .vNull
}

/// Screen pixels to a point (2 or 3 on an iPhone, 1 on an Apple TV at 1080p).
func uiScreenScale() -> V { .vDbl(Double(UIScreen.main.scale)) }

/// The safe area the root is placed inside, in points, at one edge: 0 top, 1 right, 2 bottom, 3 left.
func uiSafeInset(_ edge: V) -> V {
    let s = UI.safe
    let at: [CGFloat] = [s.top, s.right, s.bottom, s.left]
    return .vDbl(Double(at[max(0, min(3, Int(dbl(edge))))]))
}

/// `f()` each time the root of the window acting changes size: a rotation, a split view or Slide Over on an iPad, a window
/// resized.
func uiOnResize(_ f: V) -> V {
    Panes.acting.resized.append(f)
    return .vNull
}

/// The root of the window acting resized (RootViewController.viewDidLayoutSubviews): each listener told.
func uiResized() {
    if let root = UI.root { lookIf(root)?.changed() }
    for f in Panes.acting.resized { RtGuard("a resize", f, []) }
}

/// Whether a keyboard is attached (a hardware one, an iPad's Magic Keyboard), or a mouse or a trackpad.
func uiHasKeyboard() -> V {
    if #available(iOS 14.0, tvOS 14.0, *) { return .vBool(GCKeyboard.coalesced != nil) }
    return .vBool(false)
}
func uiHasPointer() -> V {
    if #available(iOS 14.0, tvOS 14.0, *) { return .vBool(GCMouse.current != nil) }
    return .vBool(false)
}

/// The event being reported: one of its modifiers (0 ctrl, 1 meta, 2 alt, 3 shift), whether a finger made it, its
/// button.
func uiModifier(_ which: V) -> V {
    let m = UI.modifiers
    return .vBool([m.0, m.1, m.2, m.3][max(0, min(3, Int(dbl(which))))])
}
/// What Option makes of the key being reported (uiOptionOf).
func uiOptionKey() -> V { .vStr(UI.option) }
func uiPointerFinger() -> V { .vBool(UI.finger) }
func uiPointerButton() -> V { .vInt(UI.button) }

// MARK: - the system's services: the clipboard, links, the text size, the screen kept on, a screen reader, settings

/// `text` on the general pasteboard, in place of what was there, with `html` beside it where there is any: an app that
/// takes styled words pastes the HTML, any other the text. An Apple TV has no pasteboard, so nothing.
func uiClipboardSet(_ text: V, _ html: V) -> V {
    #if os(iOS)
    var item: [String: Any] = ["public.utf8-plain-text": rtS(text)]
    let h = rtS(html)
    if !h.isEmpty { item["public.html"] = h }
    UIPasteboard.general.items = [item]
    #endif
    return .vNull
}
/// The pasteboard's text, "" where it holds none (iOS asks the person first where another app put it there). An
/// Apple TV has none.
func uiClipboardGet() -> V {
    #if os(iOS)
    return .vStr(UIPasteboard.general.string ?? "")
    #else
    return .vStr("")
    #endif
}

/// `url` opened by the system: the browser, or the app that owns the address. Where nothing opens it (an Apple TV has
/// no browser, so a web address opens nothing there) it is logged and nothing happens, as a link that cannot open
/// does nothing elsewhere. `done` is told whether it opened, on the main queue.
func uiOpenUrl(_ url: V, _ done: V) -> V {
    let s = rtS(url)
    guard let u = URL(string: s), u.scheme != nil else {
        print("[ui] openUrl: not an address: " + s)
        RtGuard("an address opened", done, [.vBool(false)])
        return .vNull
    }
    let held = RtHeld.hold(done)
    UIApplication.shared.open(u, options: [:]) { opened in
        print("[ui] openUrl: " + (opened ? "opened " : "nothing opens ") + s)
        DispatchQueue.main.async {
            RtHeld.release(held)
            RtGuard("an address opened", done, [.vBool(opened)])
        }
    }
    return .vNull
}

/// The text size the person chose (Display & Text Size, Larger Text: Dynamic Type) as a scale of the one an iPhone
/// comes with: body text's size at their size over its size at the default, Large (17 points), so 19/17 at Extra Large
/// and up to 53/17 at the largest accessibility size, as Android's font scale is told. 1 on an Apple TV, whose text
/// size is not followed.
func uiTextScale() -> V {
    #if os(iOS)
    let at = UITraitCollection(preferredContentSizeCategory: UIApplication.shared.preferredContentSizeCategory)
    return .vDbl(Double(UIFontMetrics(forTextStyle: .body).scaledValue(for: 17.0, compatibleWith: at) / 17.0))
    #else
    return .vDbl(1.0)
    #endif
}
/// `f(scale)` each time the person changes the text size, on the main queue, held for the collector for good as the
/// observer is.
func uiOnTextScale(_ f: V) -> V {
    #if os(iOS)
    _ = RtHeld.hold(f)
    UI.textScaleObservers.append(NotificationCenter.default.addObserver(
        forName: UIContentSizeCategory.didChangeNotification, object: nil, queue: .main) { _ in
        RtGuard("the text size", f, [uiTextScale()])
    })
    #endif
    return .vNull
}

/// The screen kept on (something is being watched without a touch), or let dim and lock as the system's idle timer
/// says: the idle timer off and on again.
func uiKeepAwake(_ on: V) -> V {
    UIApplication.shared.isIdleTimerDisabled = on.rtTrue
    return .vNull
}

/// `words` read out by VoiceOver when it next can, where it is on (a new message in a chat); nothing where it is off.
func uiAnnounce(_ words: V) -> V {
    if voiceOverHeard { print("[voiceover] announce " + rtS(words)) }
    if voiceOverRunning() {
        UIAccessibility.post(notification: .announcement, argument: rtS(words))
    }
    return .vNull
}

/// A value kept across launches (Platform.setting), in the app's UserDefaults under `everyui.<name>`, or "" when there
/// is none; "" kept forgets it.
func uiSettingGet(_ name: V) -> V {
    .vStr(UserDefaults.standard.string(forKey: "everyui." + rtS(name)) ?? "")
}
func uiSettingPut(_ name: V, _ value: V) -> V {
    let key = "everyui." + rtS(name), v = rtS(value)
    if v.isEmpty { UserDefaults.standard.removeObject(forKey: key) } else { UserDefaults.standard.set(v, forKey: key) }
    return .vNull
}
/// A setting kept as `uiSettingPut` keeps it, and written to disk before this returns (Platform.saveSettingNow): UserDefaults'
/// `synchronize`, which waits for the write where it would otherwise come in its own time. Whether it was written.
func uiSettingPutNow(_ name: V, _ value: V) -> V {
    _ = uiSettingPut(name, value)
    return .vBool(UserDefaults.standard.synchronize())
}

/// A value that must not be readable off the device (a session's token), kept across launches in the Keychain as a
/// generic password of the app's (its bundle id the service, `name` the account), readable once the device has been
/// unlocked after a restart and never moved to another device; "" where there is none, and "" kept forgets it. An app
/// the Keychain refuses (signed with no entitlements: errSecMissingEntitlement, -34018) keeps it in its UserDefaults
/// instead, as the settings are kept, and says so once.
func uiSecretGet(_ name: V) -> V {
    let n = rtS(name)
    if let known = UI.secrets[n] { return .vStr(known) }
    let value = uiSecretRead(n)
    UI.secrets[n] = value
    return .vStr(value)
}
private func uiSecretRead(_ name: String) -> String {
    var query = uiSecretQuery(name)
    query[kSecReturnData as String] = true
    query[kSecMatchLimit as String] = kSecMatchLimitOne
    var found: CFTypeRef? = nil
    if SecItemCopyMatching(query as CFDictionary, &found) == errSecSuccess, let data = found as? Data {
        return String(decoding: data, as: UTF8.self)
    }
    return UserDefaults.standard.string(forKey: "everyui.secret." + name) ?? ""
}
func uiSecretPut(_ name: V, _ value: V) -> V {
    let query = uiSecretQuery(rtS(name)), v = rtS(value), unkept = "everyui.secret." + rtS(name)
    UI.secrets[rtS(name)] = v
    SecItemDelete(query as CFDictionary)
    UserDefaults.standard.removeObject(forKey: unkept)
    if !v.isEmpty {
        var add = query
        add[kSecValueData as String] = Data(v.utf8)
        add[kSecAttrAccessible as String] = kSecAttrAccessibleAfterFirstUnlockThisDeviceOnly
        let status = SecItemAdd(add as CFDictionary, nil)
        if status != errSecSuccess {
            UserDefaults.standard.set(v, forKey: unkept)
            if !UI.secretsUnkept {
                UI.secretsUnkept = true
                print("[ui] secret: the Keychain refused one (\(status)), so secrets are kept with the settings")
            }
        }
    }
    return .vNull
}
private func uiSecretQuery(_ name: String) -> [String: Any] {
    [kSecClass as String: kSecClassGenericPassword,
     kSecAttrService as String: Bundle.main.bundleIdentifier ?? "everyui",
     kSecAttrAccount as String: name]
}

// MARK: - what nothing caught: the program's (RtReportError), Objective-C's, and a crash, told to Platform.onError

/// The app's hook for what nothing caught (Platform.onError): `f(message, stack)`. A crash the last run ended on is
/// told to it too, once, as that run's (`uiCrashGuard` kept a note of it).
func uiOnError(_ f: V) -> V {
    RtErrors.hook = f
    if let last = Crash.last {
        Crash.last = nil
        DispatchQueue.main.async { RtReportProblem("the last run", last, "") }
    }
    return .vNull
}

/// How many errors nothing caught this run has seen.
func uiErrorsSeen() -> V { .vInt(RtErrors.seen) }

/// A crash's note, kept in a file under Caches by a signal's handler, which can do no more than write to one already
/// open, and read at the next launch.
enum Crash {
    static var fd: Int32 = -1
    static var told = false
    static var last: String? = nil
    static var prefix: UnsafeMutablePointer<CChar>? = nil
}

/// Every crash heard at launch: an Objective-C exception nothing caught (told to the hook at once, its reason and its
/// stack), and a signal that ends the app (a Swift trap, a bad access, an abort), noted for the next launch to tell,
/// the app then ending as it would have, with the system's crash report. What the last run's note said is read first.
func uiCrashGuard() {
    let file = FileManager.default.urls(for: .cachesDirectory, in: .userDomainMask)[0]
        .appendingPathComponent("everyui-crash.txt")
    if let note = try? String(contentsOf: file, encoding: .utf8) {
        let said = note.trimmingCharacters(in: .whitespacesAndNewlines)
        if !said.isEmpty { Crash.last = "the app ended on " + said }
    }
    PickedFiles.clear()
    Crash.fd = open(file.path, O_WRONLY | O_CREAT | O_TRUNC, 0o644)
    Crash.prefix = strdup("signal ")
    NSSetUncaughtExceptionHandler { e in
        Crash.told = true
        RtReportProblem("Objective-C", e.name.rawValue + ": " + (e.reason ?? ""),
                        e.callStackSymbols.joined(separator: "\n"))
    }
    for s in [SIGABRT, SIGSEGV, SIGBUS, SIGILL, SIGTRAP, SIGFPE] {
        signal(s) { n in
            // only what is safe in a signal's handler: a write to a file already open, then the signal again
            if Crash.fd >= 0 && !Crash.told, let p = Crash.prefix {
                _ = write(Crash.fd, p, 7)
                var digits: (UInt8, UInt8, UInt8) = (UInt8(48 + (n / 10) % 10), UInt8(48 + n % 10), 10)
                _ = withUnsafeBytes(of: &digits) { write(Crash.fd, $0.baseAddress, 3) }
            }
            signal(n, SIG_DFL)
            raise(n)
        }
    }
}

// MARK: - the pointer: a finger, or an iPad's trackpad or mouse, to the views that listen (Android's model)

/// What a view hears of the pointer (uiOnPointer), by kind ("down", "up", "move", "click", "menu", "enter", "leave",
/// "wheel"), and how it scrolls: kept with the view (an associated object), so it goes with it.
final class PointerHandlers {
    var kinds: [String: V] = [:]
    /// 1 scrolls down, 2 across (uiSetScrollable): a drag along it is taken from what it went down on.
    var along = 0
    /// What drags itself keeps a drag from the scroll it is in (uiSetTouchDrags).
    var keepsDrag = false
    /// A finger's tap a little outside it is its own (uiSetTapReach).
    var reaches = false
    /// The hold it hears it only watches (a tip shown for one), leaving it to what has a menu (uiWatchesHold).
    var watchesHold = false
    /// Whether a touch that lands on it is its own, as Android's PressOwner.owns has it: what answers a click, a menu, a move
    /// or the lift, or is dragged. One that only watches a press go down, or a hold (a tip's, which a press hides and a
    /// hold shows), leaves the touch to what it is in.
    var owns: Bool {
        along != 0 || keepsDrag || kinds["click"] != nil || kinds["up"] != nil || kinds["move"] != nil ||
            (kinds["menu"] != nil && !watchesHold)
    }
    /// Its tip, its shape, its scroll's place and mark (HandsRuntime.swift), once any is said.
    var hands: HandsOf? = nil
}
var pointerKey: UInt8 = 0
/// Every view that has handlers, for the collector's roots while it lives.
let pointerViews = NSHashTable<UIView>.weakObjects()

func pointerHandlers(_ v: UIView, _ make: Bool) -> PointerHandlers? {
    if let h = objc_getAssociatedObject(v, &pointerKey) as? PointerHandlers { return h }
    if !make { return nil }
    let h = PointerHandlers()
    objc_setAssociatedObject(v, &pointerKey, h, .OBJC_ASSOCIATION_RETAIN_NONATOMIC)
    pointerViews.add(v)
    return h
}

func uiPointerRoots() -> [V] {
    pointerViews.allObjects.flatMap { v -> [V] in
        guard let h = pointerHandlers(v, false) else { return [] }
        return Array(h.kinds.values) + (h.hands.map { [$0.over] } ?? [])
    }
}

/// `f(x, y)` for each pointer event of `kind` on the node, at the root's coordinates in the app's units. An Apple TV
/// has none (its remote's touch surface moves the focus), so nothing is ever told there.
func uiOnPointer(_ node: V, _ kind: V, _ f: V) -> V {
    if let v = view(node) { pointerHandlers(v, true)?.kinds[rtS(kind).lowercased()] = f }
    return .vNull
}

/// The node scrolls its content down (`vertical`) or across, or not at all: a finger's drag along it is its own.
func uiSetScrollable(_ node: V, _ vertical: V, _ horizontal: V) -> V {
    if let v = view(node) { pointerHandlers(v, true)?.along = rtB(vertical) ? 1 : rtB(horizontal) ? 2 : 0 }
    return .vNull
}
func uiSetTouchDrags(_ node: V, _ on: V) -> V {
    if let v = view(node) { pointerHandlers(v, true)?.keepsDrag = rtB(on) }
    return .vNull
}
/// A finger's tap a little outside the node is the node's, where it is smaller than a fingertip (everyui.event.TapSlop).
func uiSetTapReach(_ node: V, _ on: V) -> V {
    if let v = view(node) { pointerHandlers(v, true)?.reaches = rtB(on) }
    return .vNull
}
/// `f(x, y, left, top, width, height)`: how far a finger at `x`, `y` is from the middle of a control there, or below 0
/// where it does not reach it (TapSlop.distance).
func uiOnTapReach(_ f: V) -> V {
    UI.reach = f
    return .vNull
}

/// The deepest view under `p` (in `v`'s coordinates) whose handlers `wanted` says yes to: drawn, and inside what clips
/// it; the last drawn first. A view that hears nothing lets the pointer through to what is under it, as on Android.
func pointerHit(_ v: UIView, _ p: CGPoint, _ wanted: (PointerHandlers) -> Bool) -> UIView? {
    if v.isHidden || v.alpha < 0.01 { return nil }
    // a field not being typed in lets the pointer through to what it is in, as Android's FieldView does (FieldBox)
    if fieldIdle(v) { return nil }
    let inside = v.bounds.contains(p)
    if v.clipsToBounds && !inside { return nil }
    for c in v.subviews.reversed() {
        if let found = pointerHit(c, v.convert(p, to: c), wanted) { return found }
    }
    if inside, let h = pointerHandlers(v, false), wanted(h) { return v }
    return nil
}

/// The event of `kind` to `v`, if it hears it, at `p` (the root's points) in the app's units.
func pointerFire(_ kind: String, _ v: UIView?, _ p: CGPoint) {
    guard let v = v, let f = pointerHandlers(v, false)?.kinds[kind] else { return }
    RtGuardIn(v, "pointer " + kind, f, [.vDbl(Double(p.x) / UI.scale), .vDbl(Double(p.y) / UI.scale)])
}

/// Whether the menu asked for was the app's to show, said after each asking (Pointer.menuAnswered).
func uiMenuAnswered(_ on: V) -> V {
    Touch.answered = rtB(on)
    return .vNull
}

/// What a finger held on `v` asks for its menu: `v` where it has one, else, where it answers a click or scrolls and
/// drags nothing itself, the nearest thing around it that has one, as the web's hold climbs.
func pointerHolder(_ v: UIView) -> UIView? {
    guard let own = pointerHandlers(v, false) else { return nil }
    if own.kinds["menu"] != nil { return v }
    if own.keepsDrag || (own.kinds["click"] == nil && own.along == 0) { return nil }
    var at = Panes.rooted(v) != nil ? nil : v.superview
    while let a = at {
        if pointerHandlers(a, false)?.kinds["menu"] != nil { return a }
        at = Panes.rooted(a) != nil ? nil : a.superview
    }
    return nil
}

/// The control a finger going down at `p` (the root's points) reaches though it is not on it (uiSetTapReach): the one
/// whose middle is nearest, of those shown and not covered or scrolled out of sight (their middle could be tapped). What
/// is under the finger that answers a click itself keeps the tap, unless it holds that control, as a list holds its
/// rows' buttons.
func pointerReached(_ p: CGPoint) -> UIView? {
    guard let root = UI.root, rtIsFn(UI.reach) else { return nil }
    var holder = pointerHit(root, p) { !$0.kinds.isEmpty }
    while let v = holder, pointerHandlers(v, false)?.kinds["click"] == nil {
        holder = v === root ? nil : v.superview
    }
    // (on such a control already: its own tap)
    if let v = holder, pointerHandlers(v, false)?.reaches == true { return nil }
    var found: UIView? = nil
    var nearest = 0.0
    for v in pointerViews.allObjects {
        guard let h = pointerHandlers(v, false), h.reaches, h.kinds["click"] != nil,
              v.isDescendant(of: root) else { continue }
        if let holding = holder, !v.isDescendant(of: holding) { continue }
        let box = v.convert(v.bounds, to: root)
        let numbers = [p.x, p.y, box.minX, box.minY, box.width, box.height].map { V.vDbl(Double($0) / UI.scale) }
        let far = rtDouble(RtGuard("a tap's reach", UI.reach, numbers))
        if far < 0 || (found != nil && far >= nearest) { continue }
        let middle = CGPoint(x: box.midX, y: box.midY)
        guard let top = pointerHit(root, middle, { !$0.kinds.isEmpty }), top.isDescendant(of: v) else { continue }
        found = v
        nearest = far
    }
    return found
}

/// One pointer at a time: the touch (or the trackpad's press) being followed, and what it went down on. In the whole app,
/// not in each of its windows, as the program follows one (a drag, a list's pull): a finger put down in a window while one
/// in another is followed is not heard, as a second in the same window is not.
enum Touch {
    /// The window the touch is followed in, none with no finger down.
    static weak var pane: Pane? = nil
    /// What waits for the finger to be lifted and all it did to be told.
    private static var waiting: [() -> Void] = []
    /// `f` now, or once the finger that is down is lifted and its tap has been told.
    static func afterwards(_ f: @escaping () -> Void) {
        if target == nil { f() } else { waiting.append(f) }
    }
    static func lifted() {
        let due = waiting
        waiting = []
        for f in due { f() }
    }
    static var target: UIView? = nil
    /// What the finger went down on that only watches the press (PointerHandlers.owns), the innermost first.
    static var watching: [UIView] = []
    /// The small control a finger went down near rather than on, whose click its tap is (pointerReached).
    static var reached: UIView? = nil
    static var downAt = CGPoint.zero
    static var strayed = false
    static var pressedLong = false
    /// A finger put down on a scroll still gliding, which it stopped: no tap, and no hold.
    static var caught = false
    /// Whether the last menu asked for was put up (uiMenuAnswered).
    static var answered = false
    static var taken = false
    static var held: DispatchWorkItem? = nil
    /// The link a press went down on, which its lift there follows.
    static var link: WordLink? = nil
    /// How far a finger may move and still tap, in points.
    static let slop: CGFloat = 10
}

/// A touch's phase ("down", "move", "up", "cancel") at `p`, the root's points, from RootViewController or the drive.
/// As Android has it: what it went down on hears it to the end (and the root its press, its moves and its lift, as a
/// page hears them on the web); a finger put down in a scroll still gliding stops that and is the scroll's; a finger held
/// still on what has a menu asks for it; a drag along a scroll further than a tap may is taken by the scroll (what it went
/// down on told it was lifted: takeDrag); and a lift where it went down, no further than a tap may have strayed, is a
/// click. A finger's tap near a small control, rather than on it, clicks that instead (pointerReached); the rest of the
/// touch is what it went down on's all the same.
func uiTouch(_ phase: String, _ p: CGPoint, _ finger: Bool) {
    UI.finger = finger
    // (a selection being made or carried on has the whole touch)
    if wordsTake(phase, p, finger) { return }
    let root: UIView? = UI.root
    switch phase {
    case "down":
        Wheel.stop()
        #if os(iOS)
        PlainTip.hide()
        #endif
        Touch.target = root.flatMap { pointerHit($0, p) { !$0.kinds.isEmpty } }
        // what only watches the press leaves it to what it is in that takes presses, and hears it first, as a page's would on
        // its way up: a picker's row whose words were cut short (it has a tip) held the tap, and the list never chose it
        Touch.watching = []
        if let hit = Touch.target, hit !== root, let owner = pressOwner(hit), owner !== hit {
            var at: UIView? = hit
            while let v = at, v !== owner {
                if let h = pointerHandlers(v, false), !h.kinds.isEmpty { Touch.watching.append(v) }
                at = v.superview
            }
            Touch.target = owner
        }
        let gliding = finger ? glidingScroll(Touch.target) : nil
        Touch.caught = gliding != nil
        if let g = gliding { Touch.target = g }
        Touch.downAt = p
        // (a finger that stops a glide follows no link it lands on)
        Touch.link = Touch.caught ? nil : wordLink(p)
        Touch.reached = finger && !Touch.caught && Touch.link == nil ? pointerReached(p) : nil
        Touch.strayed = false
        Touch.pressedLong = false
        Touch.taken = false
        Touch.held?.cancel()
        for v in Touch.watching { pointerFire("down", v, p) }
        pointerFire("down", Touch.target, p)
        // and the root after it: what listens there for any press (a message's buttons, kept for a press on them as
        // the click lets the focus go) heard none that landed on a button
        if Touch.target !== root { pointerFire("down", root, p) }
        let holder = Touch.target.flatMap(pointerHolder)
        let watching = Touch.watching.filter { pointerHandlers($0, false)?.kinds["menu"] != nil }
        if !Touch.caught, holder != nil || !watching.isEmpty || wordsAnswerHold(p) {
            let target = Touch.target
            // (one that asked what is around it, which put no menu up, is still a press of its own: its lift clicks)
            let ask = { (at: CGPoint) in
                Touch.answered = false
                if let h = holder {
                    Touch.pressedLong = true
                    pointerFire("menu", h, at)
                    if h !== target { Touch.pressedLong = Touch.answered }
                }
                // (each looks for itself, a turn later, whether a menu went up; and the hold it heard is no click)
                for v in watching {
                    Touch.pressedLong = true
                    pointerFire("menu", v, at)
                }
                // where the app put no menu up: a link's, or the word under the finger selected
                if !Touch.answered && watching.isEmpty && wordsHold(at) { Touch.pressedLong = true }
            }
            if UI.button == 2 {
                ask(p)
            } else {
                let pane = Panes.acting
                let held = DispatchWorkItem {
                    Touch.held = nil
                    pane.within { ask(Touch.downAt) }
                }
                Touch.held = held
                DispatchQueue.main.asyncAfter(deadline: .now() + 0.5, execute: held)
            }
        }
    case "move":
        let dx = p.x - Touch.downAt.x, dy = p.y - Touch.downAt.y
        let far = max(abs(dx), abs(dy))
        if far > Touch.slop {
            Touch.strayed = true
            Touch.held?.cancel()
            Touch.held = nil
        }
        if !Touch.taken, far > takingSlop() {
            if let scroll = pointerScrollTaking(dx, dy) {
                Touch.taken = true
                Touch.strayed = true
                Touch.held?.cancel()
                Touch.held = nil
                takeDrag(scroll, p)
            } else if let t = Touch.target, (pointerHandlers(t, false)?.along ?? 0) != 0 {
                // a scroll's own, along it or across: settled once, as the scroll settles it (DragAxis)
                Touch.taken = true
            }
        }
        pointerFire("move", Touch.target, p)
        if Touch.target !== root { pointerFire("move", root, p) }
    default:
        Touch.held?.cancel()
        Touch.held = nil
        let target = Touch.target
        pointerFire("up", target, p)
        if target !== root { pointerFire("up", root, p) }
        let tapped = phase == "up" && !Touch.pressedLong && !Touch.strayed && !Touch.caught
        var followed = false
        if Touch.caught {
            Touch.caught = false
            Touch.link = nil
        } else if phase == "up", !Touch.pressedLong, !(Touch.strayed && finger), let link = Touch.link, link.holds(p) {
            followed = true
            Touch.link = nil
            link.follow()
        } else if phase == "up", finger, !Touch.pressedLong, !Touch.strayed, let near = Touch.reached, let top = root,
           near.isDescendant(of: top) {
            // just inside its edge, as a click on it is
            let box = near.convert(near.bounds, to: top)
            pointerFire("click", near, CGPoint(x: max(box.minX + 1, min(box.maxX - 1, Touch.downAt.x)),
                                               y: max(box.minY + 1, min(box.maxY - 1, Touch.downAt.y))))
        } else if phase == "up", let t = target, !Touch.pressedLong, !(Touch.strayed && finger) {
            let at = root.map { $0.convert(p, to: t) } ?? p
            if !Touch.strayed || t.bounds.contains(at) { pointerFire("click", t, p) }
        }
        wordsLifted(p, tapped && !followed)
        Touch.link = nil
        Touch.reached = nil
        Touch.target = nil
        Touch.watching = []
        Touch.lifted()
    }
}

/// What a touch that landed on `v` is the touch of: `v`, or the nearest thing around it short of the root that takes presses,
/// where `v` does not; nil where nothing does, and it is `v`'s after all.
private func pressOwner(_ v: UIView) -> UIView? {
    var at: UIView? = v
    while let a = at, Panes.rooted(a) == nil {
        if let h = pointerHandlers(a, false), h.owns { return a }
        at = a.superview
    }
    return nil
}

/// The hold `v` hears is only watched (`only`), or asked of it after all.
func uiWatchesHold(_ node: V, _ only: V) -> V {
    if let v = view(node) { pointerHandlers(v, true)?.watchesHold = rtB(only) }
    return .vNull
}

// MARK: - the drive: input from a test, over localhost, in a build made for it (tools/apple-drive.sh)

/// The drive's hook into the program (Platform's, which answers each line), and whether the drive listens at all: only
/// in a build compiled with `-D EVERYUI_DRIVE` (tools/tvos-run.sh's) and launched with `--drive=<port>` or
/// EVERYUI_DRIVE=<port> in its environment. A release build has none of it.
func uiOnDrive(_ f: V) -> V {
    UI.drive = f
    return .vNull
}

#if EVERYUI_DRIVE

/// The port asked for at launch, or 0.
func uiDrivePort() -> Int {
    for a in CommandLine.arguments where a.hasPrefix("--drive=") { return Int(a.dropFirst(8)) ?? 0 }
    return Int(ProcessInfo.processInfo.environment["EVERYUI_DRIVE"] ?? "") ?? 0
}

func uiDriveOn() -> V { .vBool(uiDrivePort() > 0) }

/// Listen on 127.0.0.1 at the port asked for: each connection a line at a time, each line answered with one, its work
/// done on the main queue between frames.
func uiDriveStart() {
    let port = uiDrivePort()
    if port <= 0 { return }
    let server = socket(AF_INET, SOCK_STREAM, 0)
    var yes: Int32 = 1
    setsockopt(server, SOL_SOCKET, SO_REUSEADDR, &yes, socklen_t(MemoryLayout<Int32>.size))
    var address = sockaddr_in()
    address.sin_family = sa_family_t(AF_INET)
    address.sin_port = in_port_t(UInt16(port).bigEndian)
    address.sin_addr.s_addr = inet_addr("127.0.0.1")
    let bound = withUnsafePointer(to: &address) {
        $0.withMemoryRebound(to: sockaddr.self, capacity: 1) {
            bind(server, $0, socklen_t(MemoryLayout<sockaddr_in>.size))
        }
    }
    if bound != 0 || listen(server, 4) != 0 {
        // another app (another simulator's, the simulators sharing the Mac's loopback) has the port: said plainly, as
        // a drive at that port reaches that app instead
        let why = String(cString: strerror(errno))
        print("[ui] drive: ERROR could not listen on 127.0.0.1:\(port) (" + why + "): another app holds the port, and " +
              "a drive sent there reaches it, not this one; launch with another --drive=<port>")
        close(server)
        return
    }
    print("[ui] drive: listening on 127.0.0.1:\(port)")
    Thread.detachNewThread {
        while true {
            let client = accept(server, nil, nil)
            if client < 0 { continue }
            Thread.detachNewThread { uiDriveServe(client) }
        }
    }
}

func uiDriveServe(_ client: Int32) {
    var pending = Data()
    var buffer = [UInt8](repeating: 0, count: 4096)
    while true {
        let n = read(client, &buffer, buffer.count)
        if n <= 0 { break }
        pending.append(contentsOf: buffer[0..<n])
        while let end = pending.firstIndex(of: 10) {
            let line = String(decoding: pending[pending.startIndex..<end], as: UTF8.self)
                .trimmingCharacters(in: .whitespacesAndNewlines)
            pending.removeSubrange(pending.startIndex...end)
            if line.isEmpty { continue }
            let done = DispatchSemaphore(value: 0)
            var reply = ""
            DispatchQueue.main.async { uiDriveRun(line) { said in reply = said; done.signal() } }
            done.wait()
            // a reply is its lines and then an empty one, so a client reads to the empty line
            let out = Array((reply + "\n\n").utf8)
            _ = out.withUnsafeBytes { write(client, $0.baseAddress, out.count) }
        }
    }
    close(client)
}

/// One line: the program reads it (everyui.drive.Drive) and answers what to do, `<action>\t<reply>`, which is done
/// here and the reply given. The actions: `tap x y`, `hold x y ms`, `swipe x1 y1 x2 y2 ms` (the app's units), `key
/// name`, `type words` (into the text dialog that is up, else the field the keyboard is in, as its keyboard types, else
/// a key each), `mark words` and `unmark` (an input method's words composed in the field the keyboard is in, and
/// finished: its reply says how many are marked after, "marked=N", or "marked=-1" with no field), and `say` (nothing
/// to do).

func uiDriveRun(_ line: String, _ answer: @escaping (String) -> Void) {
    // `window <n>`: the lines after it are of that window of the app's (1 the first), as if the person went to it
    if line.hasPrefix("window ") {
        let n = Int(line.dropFirst(7).trimmingCharacters(in: .whitespaces)) ?? 0
        guard let pane = Panes.all.first(where: { $0.id == n }) else { answer("error no window " + String(n)); return }
        Panes.front(pane)
        answer("ok")
        return
    }
    guard rtIsFn(UI.drive) else { answer("error the app has not started"); return }
    let said = rtS(RtGuard("the drive", UI.drive, [.vStr(line)]))
    let parts = said.components(separatedBy: "\t")
    let action = parts[0]
    var reply = parts.count > 1 ? parts[1...].joined(separator: "\t") : "ok"
    // which simulator answered, and on which port, so a drive meant for another one can tell (tools/apple-drive.sh)
    if line == "ping" {
        reply += " udid=" + (ProcessInfo.processInfo.environment["SIMULATOR_UDID"] ?? "none") + " port=" +
            String(uiDrivePort())
    }
    let words = action.split(separator: " ", maxSplits: 1).map(String.init)
    let numbers = action.split(separator: " ").dropFirst().compactMap { Double($0) }
    // the app's units to the root's points
    func point(_ i: Int) -> CGPoint { CGPoint(x: numbers[i] * UI.scale, y: numbers[i + 1] * UI.scale) }
    switch words.first ?? "" {
    case "tap" where numbers.count >= 2:
        uiDrivePress(point(0), point(0), 0.06) { answer(reply) }
    case "hold" where numbers.count >= 3:
        uiDrivePress(point(0), point(0), numbers[2] / 1000.0) { answer(reply) }
    case "swipe" where numbers.count >= 5:
        #if os(tvOS)
        // over the remote's touch surface, the whole of it as large as the screen
        let size = UI.root.bounds.size
        let across = Double((point(2).x - point(0).x) / size.width), down = Double((point(2).y - point(0).y) / size.height)
        let seconds = max(numbers[4], 1) / 1000.0
        var swipe = RemoteSwipe()
        swipe.begin()
        for i in 1...10 { uiSwiped(swipe.moved(across * Double(i) / 10, down * Double(i) / 10)) }
        uiSwiped(swipe.ended(across / seconds, down / seconds))
        answer(reply)
        #else
        uiDrivePress(point(0), point(2), numbers[4] / 1000.0) { answer(reply) }
        #endif
    case "key" where words.count > 1:
        if case let (alert, close)? = UI.editing, ["Enter", "Escape", "Back"].contains(words[1]) {
            alert.dismiss(animated: false)
            close(words[1] == "Enter")
        } else {
            uiKey(words[1], true)
            uiKey(words[1], false)
        }
        answer(reply)
    case "type" where words.count > 1:
        if case let (alert, _)? = UI.editing, let field = alert.textFields?.first {
            field.text = (field.text ?? "") + words[1]
        } else if !fieldType(words[1]) {
            for c in words[1] {
                uiKey(String(c), true)
                uiKey(String(c), false)
            }
        }
        answer(reply)
    case "mark" where words.count > 1:
        answer(reply + " marked=" + String(fieldMark(words[1])))
    case "unmark":
        answer(reply + " marked=" + String(fieldMark(nil)))
    default:
        answer(reply)
    }
}

/// A finger down at `from`, moved to `to` over `seconds` (a frame at a time) and lifted there, through uiTouch as a
/// real one is.
func uiDrivePress(_ from: CGPoint, _ to: CGPoint, _ seconds: Double, _ done: @escaping () -> Void) {
    UI.button = 0
    let pane = Panes.acting
    uiTouch("down", from, true)
    let steps = max(1, Int(seconds * 60.0))
    func step(_ i: Int) { pane.within { stepped(i) } }
    func stepped(_ i: Int) {
        let t = CGFloat(i) / CGFloat(steps)
        let p = CGPoint(x: from.x + (to.x - from.x) * t, y: from.y + (to.y - from.y) * t)
        if from != to { uiTouch("move", p, true) }
        if i >= steps {
            uiTouch("up", to, true)
            done()
        } else {
            DispatchQueue.main.asyncAfter(deadline: .now() + seconds / Double(steps)) { step(i + 1) }
        }
    }
    DispatchQueue.main.asyncAfter(deadline: .now() + seconds / Double(steps)) { step(1) }
}

#else

func uiDriveOn() -> V { .vBool(false) }
func uiDriveStart() {}

#endif

// @needs uiLocation uiVisits
// MARK: - the location (everyui.location): Core Location on an iPhone or an iPad; an Apple TV gives an app none

/// A location manager and what its delegate tells: a fix, a failure, the leave changed, a visit. One for each request
/// (a fix, a watch, the leave asked for) and one for the visits, kept in `Loc` while it is wanted.
final class LocationBox: NSObject, CLLocationManagerDelegate {
    let manager = CLLocationManager()
    var fixed: ((CLLocation) -> Void)? = nil
    var failed: ((Error) -> Void)? = nil
    var authorized: (() -> Void)? = nil
    #if os(iOS)
    var visited: ((CLVisit) -> Void)? = nil
    #endif
    var answered = false
    var held = 0
    var observers: [NSObjectProtocol] = []

    override init() {
        super.init()
        manager.delegate = self
    }

    func locationManager(_ manager: CLLocationManager, didUpdateLocations locations: [CLLocation]) {
        if let l = locations.last { fixed?(l) }
    }
    func locationManager(_ manager: CLLocationManager, didFailWithError error: Error) { failed?(error) }
    func locationManagerDidChangeAuthorization(_ manager: CLLocationManager) { authorized?() }
    #if os(iOS)
    func locationManager(_ manager: CLLocationManager, didVisit visit: CLVisit) { visited?(visit) }
    #endif
}

enum Loc {
    static var boxes: [Int: LocationBox] = [:]
    static var next = 0
    static var visits: LocationBox? = nil

    static func keep(_ box: LocationBox) -> Int {
        next += 1
        boxes[next] = box
        return next
    }

    /// 0 not asked, 1 refused or restricted, 2 while in use, 3 always.
    static func status(_ m: CLLocationManager) -> Int {
        switch m.authorizationStatus {
        case .notDetermined: return 0
        case .authorizedWhenInUse: return 2
        case .authorizedAlways: return 3
        default: return 1
        }
    }

    /// "L,lat,lon,accuracy,altitude,heading,speed,time", an unknown one empty, the time in milliseconds since 1970.
    static func said(_ l: CLLocation) -> String {
        let known = { (ok: Bool, v: Double) -> String in ok ? String(v) : "" }
        return "L," + [String(l.coordinate.latitude), String(l.coordinate.longitude), String(max(0.0, l.horizontalAccuracy)),
                       known(l.verticalAccuracy >= 0, l.altitude), known(l.course >= 0, l.course),
                       known(l.speed >= 0, l.speed), String(Int64(l.timestamp.timeIntervalSince1970 * 1000.0))]
            .joined(separator: ",")
    }

    /// An error as uiLocationCurrent says one: refused, no fix, or its words.
    static func said(_ e: Error) -> String {
        if let c = e as? CLError {
            if c.code == .denied { return "D" }
            if c.code == .locationUnknown { return "U" }
        }
        return "F," + e.localizedDescription
    }
}

func uiLocationStatus() -> V {
    #if os(iOS)
    return .vInt(Loc.status(CLLocationManager()))
    #else
    return .vInt(-1)
    #endif
}

/// The leave asked for (while in use, or `always`), and `done(status)` once the person has answered: as the leave
/// changes, or as the app comes back to the front. iOS shows each prompt once; where it shows none the app never leaves
/// the front, and the status as it is answers a second later.
func uiLocationAsk(_ always: V, _ done: V) -> V {
    #if os(iOS)
    let box = LocationBox()
    let id = Loc.keep(box)
    let held = RtHeld.hold(done)
    let before = Loc.status(box.manager)
    var shown = false
    let answer = {
        if box.answered { return }
        box.answered = true
        box.authorized = nil
        box.observers.forEach { NotificationCenter.default.removeObserver($0) }
        Loc.boxes.removeValue(forKey: id)
        RtHeld.release(held)
        RtGuard("the location asked for", done, [.vInt(Loc.status(box.manager))])
    }
    box.authorized = { if Loc.status(box.manager) != before { answer() } }
    box.observers.append(NotificationCenter.default.addObserver(forName: UIApplication.willResignActiveNotification,
        object: nil, queue: .main) { _ in shown = true })
    box.observers.append(NotificationCenter.default.addObserver(forName: UIApplication.didBecomeActiveNotification,
        object: nil, queue: .main) { _ in DispatchQueue.main.asyncAfter(deadline: .now() + 0.5) { answer() } })
    DispatchQueue.main.asyncAfter(deadline: .now() + 1.0) { if !shown { answer() } }
    if always.rtTrue { box.manager.requestAlwaysAuthorization() } else { box.manager.requestWhenInUseAuthorization() }
    #else
    RtGuard("the location asked for", done, [.vInt(-1)])
    #endif
    return .vNull
}

/// One fix (`requestLocation`, which works with the app woken in the background where the leave is always), given to
/// `done` as `Loc.said` says it, or "U" after `timeout` seconds.
func uiLocationCurrent(_ precise: V, _ timeout: V, _ done: V) -> V {
    #if os(iOS)
    let box = LocationBox()
    let id = Loc.keep(box)
    let held = RtHeld.hold(done)
    let finish = { (said: String) in
        if box.answered { return }
        box.answered = true
        box.fixed = nil
        box.failed = nil
        Loc.boxes.removeValue(forKey: id)
        RtHeld.release(held)
        RtGuard("a position", done, [.vStr(said)])
    }
    box.manager.desiredAccuracy = precise.rtTrue ? kCLLocationAccuracyBest : kCLLocationAccuracyHundredMeters
    box.fixed = { l in finish(Loc.said(l)) }
    box.failed = { e in finish(Loc.said(e)) }
    DispatchQueue.main.asyncAfter(deadline: .now() + max(1.0, dbl(timeout))) { finish("U") }
    box.manager.requestLocation()
    #else
    RtGuard("a position", done, [.vStr("U")])
    #endif
    return .vNull
}

/// The last fix Core Location kept, or "".
func uiLocationLast() -> V {
    #if os(iOS)
    if let l = CLLocationManager().location { return .vStr(Loc.said(l)) }
    #endif
    return .vStr("")
}

/// Each fix `distance` metres from the last (0: every one) to `heard`, until uiLocationUnwatch with the id answered.
func uiLocationWatch(_ precise: V, _ distance: V, _ heard: V) -> V {
    #if os(iOS)
    let box = LocationBox()
    let id = Loc.keep(box)
    box.held = RtHeld.hold(heard)
    box.manager.desiredAccuracy = precise.rtTrue ? kCLLocationAccuracyBest : kCLLocationAccuracyHundredMeters
    box.manager.distanceFilter = dbl(distance) > 0 ? dbl(distance) : kCLDistanceFilterNone
    box.fixed = { l in RtGuard("a position watched", heard, [.vStr(Loc.said(l))]) }
    box.failed = { e in RtGuard("a position watched", heard, [.vStr(Loc.said(e))]) }
    box.manager.startUpdatingLocation()
    return .vInt(id)
    #else
    return .vInt(-1)
    #endif
}
func uiLocationUnwatch(_ id: V) -> V {
    #if os(iOS)
    if let box = Loc.boxes.removeValue(forKey: Int(dbl(id))) {
        box.manager.stopUpdatingLocation()
        box.fixed = nil
        box.failed = nil
        RtHeld.release(box.held)
    }
    #endif
    return .vNull
}

/// The system's visits (CLVisit) to `heard`, in place of any heard before: "A" while it is there, "D" once it has gone,
/// then ",lat,lon,accuracy,arrived,departed" in milliseconds since 1970 (-1 where it has not departed). Called again
/// as the app starts, so a visit that woke it is heard. Whether they are monitored: an iPhone's or an iPad's.
func uiVisitsStart(_ heard: V) -> V {
    #if os(iOS)
    _ = uiVisitsStop()
    let box = LocationBox()
    box.held = RtHeld.hold(heard)
    box.visited = { v in
        let here = v.departureDate == Date.distantFuture
        let millis = { (d: Date) -> String in String(Int64(d.timeIntervalSince1970 * 1000.0)) }
        let arrived = v.arrivalDate == Date.distantPast ? (here ? millis(Date()) : millis(v.departureDate)) : millis(v.arrivalDate)
        let said = (here ? "A" : "D") + "," + String(v.coordinate.latitude) + "," + String(v.coordinate.longitude) + "," +
            String(max(0.0, v.horizontalAccuracy)) + "," + arrived + "," + (here ? "-1" : millis(v.departureDate))
        RtGuard("a visit", heard, [.vStr(said)])
    }
    box.manager.startMonitoringVisits()
    Loc.visits = box
    return .vBool(true)
    #else
    return .vBool(false)
    #endif
}
func uiVisitsStop() -> V {
    #if os(iOS)
    if let box = Loc.visits {
        box.manager.stopMonitoringVisits()
        box.visited = nil
        RtHeld.release(box.held)
        Loc.visits = nil
    }
    #endif
    return .vNull
}
// @end needs

// MARK: - pictures of the app (everyui.capture.Snapshot, Platform.screenshot)

/// `data` as a Scala `Array[Byte]`: numbers from -128 to 127.
func uiBytes(_ data: Data) -> V { rtArr(data.map { V.vInt(Int(Int8(bitPattern: $0))) }) }

/// What shows behind `v`: the first solid ground of its own or of a view round it, else white.
func groundBehind(_ v: UIView) -> UIColor {
    var at: UIView? = v
    while let u = at {
        if let c = u.backgroundColor, c.cgColor.alpha >= 1 { return c }
        at = u.superview
    }
    return .white
}

/// `v` and all in it drawn again by UIKit, `scale` pixels to each of its points, over what is behind it; nil where it
/// has no size, or in the background, where nothing is drawn. Only the app's own views are in it: not the keyboard, a
/// picker or a share sheet of the system's, nor another app. Where UIKit says it lacks something of what it drew (a
/// player's picture, a view in no window), the layers are drawn themselves, with nothing where that would be.
func pictureOf(_ v: UIView, _ scale: Double) -> UIImage? {
    let box = CGRect(origin: .zero, size: v.bounds.size)
    guard scale > 0, Double(box.width) * scale >= 0.5, Double(box.height) * scale >= 0.5,
          UIApplication.shared.applicationState != .background else { return nil }
    let format = UIGraphicsImageRendererFormat()
    format.scale = CGFloat(scale)
    format.opaque = true
    format.preferredRange = .standard
    let ground = groundBehind(v)
    return UIGraphicsImageRenderer(size: box.size, format: format).image { cx in
        ground.setFill()
        cx.fill(box)
        if !v.drawHierarchy(in: box, afterScreenUpdates: true) {
            ground.setFill()
            cx.fill(box)
            v.layer.render(in: cx.cgContext)
        }
    }
}

/// `image` as a PNG, written off the main queue, to `done(bytes, width, height)`: no bytes for none.
func uiSnapshotTo(_ image: UIImage?, _ done: V) -> V {
    let held = RtHeld.hold(done)
    DispatchQueue.global(qos: .userInitiated).async {
        let png = image?.pngData() ?? Data()
        let width = image?.cgImage?.width ?? 0
        let height = image?.cgImage?.height ?? 0
        DispatchQueue.main.async {
            RtHeld.release(held)
            RtGuard("a snapshot", done, [uiBytes(png), .vInt(width), .vInt(height)])
        }
    }
    return .vNull
}

/// A node, whose points are the app's units, `scale` times its size.
func uiSnapshot(_ node: V, _ scale: V, _ done: V) -> V {
    uiSnapshotTo(view(node).flatMap { pictureOf($0, dbl(scale)) }, done)
}

/// The app's window, `scale` times its size in the app's units (UI.scale of its points to each).
func uiSnapshotWindow(_ scale: V, _ done: V) -> V {
    let shown: UIView? = UI.root?.window
    return uiSnapshotTo(shown.flatMap { pictureOf($0, dbl(scale) / max(0.01, UI.scale)) }, done)
}

/// The app's window as a PNG in base64, in the screen's own pixels but no more than 1920 across; "" where there is none.
func uiScreenshot() -> V {
    guard let w = UI.root?.window, w.bounds.width > 0 else { return .vStr("") }
    let scale = min(Double(UIScreen.main.scale), 1920.0 / Double(w.bounds.width))
    return .vStr(pictureOf(w, scale)?.pngData()?.base64EncodedString() ?? "")
}

/// Where a run of the app keeps its copies of the files the person picked, until it next starts.
enum PickedFiles {
    static let all = FileManager.default.temporaryDirectory.appendingPathComponent("everyui-picked")
    static let run = all.appendingPathComponent(UUID().uuidString)

    /// What earlier runs kept deleted, off the main queue: once, as the app starts (uiCrashGuard).
    static func clear() {
        let keep = run.lastPathComponent
        DispatchQueue.global(qos: .utility).async {
            let names = (try? FileManager.default.contentsOfDirectory(atPath: all.path)) ?? []
            for name in names where name != keep { try? FileManager.default.removeItem(at: all.appendingPathComponent(name)) }
        }
    }
}

// @needs uiFilePick uiFileRead
// MARK: - files the person picks (everyui.file.Files): the photo library and Files on an iPhone or an iPad

#if os(iOS)
/// A file picked, as the app keeps it: its name, its type, its size and the app's own copy.
struct PickedCopy {
    let name: String
    let mime: String
    let size: Int
    let url: URL
}

/// One pick, from its picker opening to its files told: the delegate of whichever picker is up, answered once. Both
/// pickers run outside the app and hand over only what is chosen, so neither needs leave nor a purpose string.
final class FilePick: NSObject, PHPickerViewControllerDelegate, UIDocumentPickerDelegate,
                      UIAdaptivePresentationControllerDelegate {
    /// The pick whose picker is up, which UIKit holds only weakly.
    static var up: FilePick? = nil
    /// The window it is over, which its files are told in; closed, they are none.
    private let pane = Panes.acting

    let file: V
    let done: V
    let heldFile: Int
    let heldDone: Int
    /// Whether the app asked for HEIC by name, and so takes a photo as it is.
    let keepsHeic: Bool
    var answered = false

    init(_ file: V, _ done: V, _ keepsHeic: Bool) {
        self.file = file
        self.done = done
        self.keepsHeic = keepsHeic
        heldFile = RtHeld.hold(file)
        heldDone = RtHeld.hold(done)
        super.init()
        pane.ends[ObjectIdentifier(self)] = { [weak self] in self?.gather(0) { _, _ in } }
    }

    /// The system's types for the web's `accept` words; one it does not know is passed over.
    static func types(_ words: [String]) -> [UTType] {
        words.compactMap { w in
            switch w {
            case "image/*": return .image
            case "video/*": return .movie
            case "audio/*": return .audio
            case "text/*": return .text
            case "*/*": return .item
            default: return w.hasPrefix(".") ? UTType(filenameExtension: String(w.dropFirst())) : UTType(mimeType: w)
            }
        }
    }

    // the photo library: what was chosen, none where it was closed
    func picker(_ picker: PHPickerViewController, didFinishPicking results: [PHPickerResult]) {
        picker.dismiss(animated: true)
        let providers = results.map { $0.itemProvider }
        gather(providers.count) { i, got in self.load(providers[i], got) }
    }

    // Files: its copies are in the app's own inbox, moved from there
    func documentPicker(_ controller: UIDocumentPickerViewController, didPickDocumentsAt urls: [URL]) {
        gather(urls.count) { i, got in
            DispatchQueue.global(qos: .userInitiated).async {
                got(self.keep(urls[i], urls[i].lastPathComponent))
                try? FileManager.default.removeItem(at: urls[i])
            }
        }
    }
    func documentPickerWasCancelled(_ controller: UIDocumentPickerViewController) { gather(0) { _, _ in } }

    // either swept down, which neither picker says of itself
    func presentationControllerDidDismiss(_ presentationController: UIPresentationController) { gather(0) { _, _ in } }

    /// Each of `count` files loaded at once, wherever each comes from, then all told in the order they were chosen.
    private func gather(_ count: Int, _ load: @escaping (Int, @escaping (PickedCopy?) -> Void) -> Void) {
        if answered { return }
        answered = true
        pane.ends.removeValue(forKey: ObjectIdentifier(self))
        if FilePick.up === self { FilePick.up = nil }
        var copies = [PickedCopy?](repeating: nil, count: count)
        let group = DispatchGroup()
        for i in 0..<count {
            group.enter()
            load(i) { copy in
                DispatchQueue.main.async {
                    copies[i] = copy
                    group.leave()
                }
            }
        }
        group.notify(queue: .main) {
            RtHeld.release(self.heldFile)
            RtHeld.release(self.heldDone)
            self.pane.within {
                for c in copies.compactMap({ $0 }) {
                    RtGuard("a picked file", self.file, [.vStr(c.name), .vStr(c.mime), .vDbl(Double(c.size)),
                                                         .vStr(c.url.absoluteString)])
                }
                RtGuard("a pick", self.done, [])
            }
        }
    }

    /// What the library has of one picked, copied while it lends it: a picture's own form (JPEG before HEIC, unless HEIC
    /// was asked for), else a video's. A photo that is only in iCloud is fetched first.
    private func load(_ provider: NSItemProvider, _ got: @escaping (PickedCopy?) -> Void) {
        let types = provider.registeredTypeIdentifiers.compactMap { UTType($0) }
        let pictures = types.filter { $0.conforms(to: .image) }
        let plain = keepsHeic ? nil : pictures.first { !FilePick.isHeic($0) }
        guard let type = plain ?? pictures.first ?? types.first(where: { $0.conforms(to: .movie) }) else {
            print("[ui] pick: a photo in no form the app can read")
            got(nil)
            return
        }
        let named = provider.suggestedName
        provider.loadFileRepresentation(forTypeIdentifier: type.identifier) { url, error in
            guard let url = url else {
                print("[ui] pick: a file could not be read: " + (error?.localizedDescription ?? "no file"))
                got(nil)
                return
            }
            // the library's name for it often comes without its extension
            var name = named ?? url.lastPathComponent
            let end = "." + url.pathExtension
            if !url.pathExtension.isEmpty, !name.lowercased().hasSuffix(end.lowercased()) { name += end }
            got(self.keep(url, name))
        }
    }

    static func isHeic(_ t: UTType) -> Bool { t.conforms(to: .heic) || t.conforms(to: .heif) }

    /// `from` copied into a directory of its own, named `name`, a HEIC picture written as a JPEG.
    private func keep(_ from: URL, _ name: String) -> PickedCopy? {
        let files = FileManager.default
        let dir = PickedFiles.run.appendingPathComponent(UUID().uuidString)
        var to = dir.appendingPathComponent(name.replacingOccurrences(of: "/", with: "-"))
        do {
            try files.createDirectory(at: dir, withIntermediateDirectories: true)
            if !keepsHeic, let t = UTType(filenameExtension: from.pathExtension), FilePick.isHeic(t) {
                to = to.deletingPathExtension().appendingPathExtension("jpg")
                guard FilePick.jpeg(from, to) else {
                    print("[ui] pick: a HEIC picture could not be written as a JPEG")
                    return nil
                }
            } else {
                try files.copyItem(at: from, to: to)
            }
            let size = (try files.attributesOfItem(atPath: to.path)[.size] as? NSNumber)?.intValue ?? 0
            let mime = UTType(filenameExtension: to.pathExtension)?.preferredMIMEType ?? ""
            return PickedCopy(name: to.lastPathComponent, mime: mime, size: size, url: to)
        } catch {
            print("[ui] pick: a file could not be kept: " + error.localizedDescription)
            return nil
        }
    }

    /// The picture at `from` as a JPEG at `to`, at its size, with what it says of itself (which way up it is).
    static func jpeg(_ from: URL, _ to: URL) -> Bool {
        guard let source = CGImageSourceCreateWithURL(from as CFURL, nil),
              let out = CGImageDestinationCreateWithURL(to as CFURL, UTType.jpeg.identifier as CFString, 1, nil)
        else { return false }
        CGImageDestinationAddImageFromSource(out, source, CGImageSourceGetPrimaryImageIndex(source),
                                             [kCGImageDestinationLossyCompressionQuality: 0.9] as CFDictionary)
        return CGImageDestinationFinalize(out)
    }
}
#endif

/// The system's picker over the app (`types`, the web's `accept` words a line each): the photo library where they are
/// all pictures and videos, Files otherwise. Each file chosen to `file`, then `done`. A pick asked for while a picker is
/// up is answered at once, with nothing, as is any on an Apple TV.
func uiFilePick(_ types: V, _ multiple: V, _ file: V, _ done: V) -> V {
    #if os(iOS)
    let words = rtS(types).split(separator: "\n").map(String.init)
    var top = UI.root?.window?.rootViewController
    while let shown = top?.presentedViewController { top = shown }
    guard FilePick.up == nil, let over = top else {
        RtGuard("a pick", done, [])
        return .vNull
    }
    let kinds = FilePick.types(words)
    let several = rtB(multiple)
    let pick = FilePick(file, done, words.contains { $0.contains("heic") || $0.contains("heif") })
    let picker: UIViewController
    // (the library has no SVG to offer)
    if !kinds.isEmpty, kinds.allSatisfy({ ($0.conforms(to: .image) || $0.conforms(to: .movie)) && !$0.conforms(to: .svg) }) {
        // with no photo library named it asks no leave
        var config = PHPickerConfiguration()
        config.selectionLimit = several ? 0 : 1
        config.preferredAssetRepresentationMode = pick.keepsHeic ? .current : .compatible
        var offered: [PHPickerFilter] = []
        if kinds.contains(where: { $0.conforms(to: .image) }) { offered.append(.images) }
        if kinds.contains(where: { $0.conforms(to: .movie) }) { offered.append(.videos) }
        config.filter = .any(of: offered)
        let photos = PHPickerViewController(configuration: config)
        photos.delegate = pick
        picker = photos
    } else {
        let documents = UIDocumentPickerViewController(forOpeningContentTypes: kinds.isEmpty ? [.item] : kinds, asCopy: true)
        documents.allowsMultipleSelection = several
        documents.delegate = pick
        picker = documents
    }
    FilePick.up = pick
    picker.presentationController?.delegate = pick
    uiPressesOver()
    over.present(picker, animated: true)
    #else
    RtGuard("a pick", done, [])
    #endif
    return .vNull
}

/// A piece of a picked file (uiFilePick's address), or all from `offset` on for a `length` below 0, read off the main
/// queue: none where it is past the end or cannot be read.
func uiFileRead(_ address: V, _ offset: V, _ length: V, _ done: V) -> V {
    let path = URL(string: rtS(address))?.path ?? ""
    let from = UInt64(max(0.0, dbl(offset)))
    let count = Int(dbl(length))
    let held = RtHeld.hold(done)
    DispatchQueue.global(qos: .userInitiated).async {
        var data = Data()
        do {
            let handle = try FileHandle(forReadingFrom: URL(fileURLWithPath: path))
            defer { try? handle.close() }
            try handle.seek(toOffset: from)
            data = try (count < 0 ? handle.readToEnd() : handle.read(upToCount: count)) ?? Data()
        } catch {
            print("[ui] a picked file could not be read: " + error.localizedDescription)
        }
        DispatchQueue.main.async {
            RtHeld.release(held)
            RtGuard("a file read", done, [uiBytes(data)])
        }
    }
    return .vNull
}
// @end needs

/// Whether VoiceOver is on: what it is given of a node is worked out only then (RenderNode.readerFocus).
func uiVoiceOverOn() -> V {
    return .vBool(voiceOverRunning())
}

/// Whether this is a build made to be tried (Platform.debugBuild): a release passes neither flag.
func uiDebugBuild() -> V {
#if EVERYUI_DRIVE || DEBUG
    return .vBool(true)
#else
    return .vBool(false)
#endif
}

/// Whether VoiceOver is on; in a build made to be driven (-D EVERYUI_DRIVE), also where the app was launched with
/// `--voiceover=heard`, which says on the console what VoiceOver is given ("[voiceover] focus <label> | <hint>",
/// "[voiceover] announce <words>"), so a check (tvos/macCheck) reads it with no VoiceOver speaking on the Mac.
func voiceOverRunning() -> Bool {
    voiceOverHeard || UIAccessibility.isVoiceOverRunning
}

#if EVERYUI_DRIVE
let voiceOverHeard = CommandLine.arguments.contains("--voiceover=heard")
#else
let voiceOverHeard = false
#endif

/// UIKit's accessibility trait by its name ("button", "header"), none for a name it does not know.
func accessTrait(_ name: String) -> UIAccessibilityTraits {
    switch name {
    case "button": return .button
    case "link": return .link
    case "header": return .header
    case "image": return .image
    case "adjustable": return .adjustable
    case "searchField": return .searchField
    case "selected": return .selected
    case "notEnabled": return .notEnabled
    case "staticText": return .staticText
    default: return []
    }
}

/// What VoiceOver reads of a node's view (RenderNode's ReaderState): whether it is an element of its own, its label,
/// its traits by name, its value and its hint, each left to UIKit where it is "" (a label's own words, a label's
/// static text). A group of others with a name (a dialog by its title, a named list) is never an element, which would
/// hide what is in it from VoiceOver: UIKit's semantic group, its name read as VoiceOver comes into it.
func uiAccess(_ node: V, _ element: V, _ group: V, _ label: V, _ traits: V, _ value: V, _ hint: V) -> V {
    guard let v = view(node) else { return .vNull }
    // a field: its own UITextField or UITextView named and hinted, read as the field it is (its words its value, its
    // traits and being out of use UIKit's)
    if let e = fieldEditor(v) {
        let l = rtS(label)
        e.accessibilityLabel = l.isEmpty ? nil : l
        let h = rtS(hint)
        e.accessibilityHint = h.isEmpty ? nil : h
        return .vNull
    }
    let l = rtS(label)
    v.isAccessibilityElement = element.rtTrue
    v.accessibilityContainerType = group.rtTrue ? .semanticGroup : .none
    v.accessibilityLabel = l.isEmpty ? nil : l
    var t: UIAccessibilityTraits = []
    for name in rtS(traits).split(separator: " ") { t.insert(accessTrait(String(name))) }
    if v is UILabel { t.insert(.staticText) }
    v.accessibilityTraits = t
    let s = rtS(value)
    v.accessibilityValue = s.isEmpty ? nil : s
    let h = rtS(hint)
    v.accessibilityHint = h.isEmpty ? nil : h
    return .vNull
}

/// A node's view, and everything under it, passed over by VoiceOver or not: what an open dialog covers.
func uiReaderHidden(_ node: V, _ hidden: V) -> V {
    view(node)?.accessibilityElementsHidden = hidden.rtTrue
    return .vNull
}

/// The app's focus landed on a node: where VoiceOver is on, its view named and hinted as given (each where it is not
/// ""), made an element of its own, and VoiceOver's focus moved to it (a layout change naming it), as the app's focus
/// is not UIKit's.
func uiReaderFocus(_ node: V, _ label: V, _ hint: V) -> V {
    guard voiceOverRunning(), let found = view(node) else { return .vNull }
    // (a field's own UITextField or UITextView, which VoiceOver reads as a field)
    let v = fieldEditor(found) ?? found
    let l = rtS(label)
    if voiceOverHeard { print("[voiceover] focus " + l + (rtS(hint).isEmpty ? "" : " | " + rtS(hint))) }
    if !l.isEmpty {
        v.accessibilityLabel = l
        // (a group of others is none, or what is in it could not be read, but where it has no words in it to read)
        var words: [String] = []
        if v.accessibilityContainerType == .semanticGroup { wordsWithin(v, &words) }
        if words.isEmpty { v.isAccessibilityElement = true }
    }
    let h = rtS(hint)
    // (what describes it on the screen is in `h` as it is now, and read by the view itself as it is when asked)
    if !h.isEmpty && relations(found, false)?.describer == nil { v.accessibilityHint = h }
    UIAccessibility.post(notification: .layoutChanged, argument: v)
    return .vNull
}
