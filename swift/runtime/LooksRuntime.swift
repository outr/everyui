// everyui — how a node's box looks on UIKit: its rounded corners, its edge, its shadows and its focus ring, as the web
// draws them with CSS. Each is a layer of the view's own, kept and changed rather than made again, and all of a view's
// are given to it together as it is next laid out (Look.apply), however many were set since.

import UIKit
import CoreText
import QuartzCore

/// What keeps a layer of ours from moving to what it is set to: Core Animation eases every change of a layer that is no
/// view's over a quarter of a second, where the app's own animation has said what it is in each frame.
final class StillLayers: NSObject, CALayerDelegate {
    static let shared = StillLayers()
    func action(for layer: CALayer, forKey event: String) -> CAAction? { NSNull() }
}

/// A layer whose changes show at once, as sharp as the screen.
func stillLayer<L: CALayer>(_ layer: L) -> L {
    layer.delegate = StillLayers.shared
    layer.contentsScale = UIScreen.main.scale * CGFloat(max(1.0, UI.scale))
    return layer
}

/// The corner a box of `size` is rounded by where `radius` was asked for: half its shorter side at the most, as CSS has
/// it, so a pill is asked for with any radius large enough.
func cornerWithin(_ radius: CGFloat, _ size: CGSize) -> CGFloat {
    max(0, min(radius, min(size.width, size.height) / 2))
}

/// `box` with its corners rounded by `radius`.
func roundedBox(_ box: CGRect, _ radius: CGFloat) -> CGPath {
    let corner = cornerWithin(radius, box.size)
    if corner <= 0 { return CGPath(rect: box, transform: nil) }
    return CGPath(roundedRect: box, cornerWidth: corner, cornerHeight: corner, transform: nil)
}

/// One shadow under a box, as CSS has it: moved by `x` and `y`, blurred over `blur`, the box grown by `spread` first.
struct BoxShadow: Equatable {
    let x: CGFloat
    let y: CGFloat
    let blur: CGFloat
    let spread: CGFloat
    let colour: UIColor
}

/// A ring round a box, outside it.
struct BoxRing: Equatable {
    let colour: UIColor
    let width: CGFloat
    let offset: CGFloat
}

/// A gradient as the seam gives it (everyui.Gradient.encoded: "#rrggbbaa at,#rrggbbaa at"): along a line at `angle`
/// degrees as CSS has it (0 up, 90 to the right), or from a point out to a circle round it.
///
/// Its colours are blended as CSS blends them, each as much as it covers: one that fades to clear keeps its colour as it
/// goes, where a layer blends the colour and the cover apart, and fading to a clear black goes grey on the way. So a
/// clear stop is given the colour beside it, and between two others that cover differently a few stops are put where
/// CSS would have them.
final class Wash {
    /// Where a radial one starts and how far it reaches, in the box.
    struct Circle { let x: CGFloat; let y: CGFloat; let radius: CGFloat }
    private typealias Stop = (r: CGFloat, g: CGFloat, b: CGFloat, a: CGFloat, at: CGFloat)
    let colours: [CGColor]
    let places: [CGFloat]
    let solid: Bool
    let angle: CGFloat
    let circle: Circle?

    /// nil for no stops. A `radius` below 0 is a linear one.
    init?(_ stops: String, angle: Double, x: Double, y: Double, radius: Double) {
        var given: [Stop] = []
        for stop in stops.split(separator: ",") {
            let parts = stop.split(separator: " ").map(String.init)
            guard parts.count == 2 else { continue }
            var (r, g, b, a) = (CGFloat(0), CGFloat(0), CGFloat(0), CGFloat(0))
            uiColor(parts[0]).getRed(&r, green: &g, blue: &b, alpha: &a)
            // (a stop before the one it follows is where that one is, and none is off the line)
            let at = max(given.last?.at ?? 0, min(1, CGFloat(Double(parts[1]) ?? 0)))
            given.append((r, g, b, a, at))
        }
        guard let first = given.first, let last = given.last else { return nil }
        if given.count == 1 { given.append((first.r, first.g, first.b, first.a, 1)) }
        solid = given.allSatisfy { $0.a >= 1 }
        var all: [Stop] = []
        for (p, q) in zip(given, given.dropFirst()) {
            if p.a == 0 { all.append((q.r, q.g, q.b, 0, p.at)) } else { all.append(p) }
            if q.a == 0 { all.append((p.r, p.g, p.b, 0, q.at)) }
            else if p.a != 0 && p.a != q.a && (p.r != q.r || p.g != q.g || p.b != q.b) {
                for i in 1..<8 {
                    let t = CGFloat(i) / 8
                    let from: CGFloat = p.a * (1 - t)
                    let to: CGFloat = q.a * t
                    let a: CGFloat = from + to
                    let r: CGFloat = (p.r * from + q.r * to) / a
                    let g: CGFloat = (p.g * from + q.g * to) / a
                    let b: CGFloat = (p.b * from + q.b * to) / a
                    let at: CGFloat = p.at + (q.at - p.at) * t
                    all.append((r, g, b, a, at))
                }
            }
        }
        if last.a > 0 { all.append(given[given.count - 1]) }
        colours = all.map { UIColor(red: $0.r, green: $0.g, blue: $0.b, alpha: $0.a).cgColor }
        places = all.map { $0.at }
        self.angle = CGFloat(angle)
        circle = radius < 0 ? nil : Circle(x: CGFloat(x), y: CGFloat(y), radius: max(0.01, CGFloat(radius)))
    }

    /// Where a linear one starts and ends in a box of `size`: on the line through its middle, as long as takes the
    /// first and last colours to its corners.
    func ends(_ size: CGSize) -> (CGPoint, CGPoint) {
        let turn = angle * .pi / 180
        let (across, up) = (sin(turn), cos(turn))
        let half = (abs(size.width * across) + abs(size.height * up)) / 2
        return (CGPoint(x: size.width / 2 - across * half, y: size.height / 2 + up * half),
                CGPoint(x: size.width / 2 + across * half, y: size.height / 2 - up * half))
    }

    /// Given to a layer of the box's `size`.
    func give(_ layer: CAGradientLayer, _ size: CGSize) {
        let (w, h) = (max(size.width, 0.01), max(size.height, 0.01))
        layer.colors = colours
        layer.locations = places.map { NSNumber(value: Double($0)) }
        if let c = circle {
            layer.type = .radial
            layer.startPoint = CGPoint(x: c.x / w, y: c.y / h)
            layer.endPoint = CGPoint(x: (c.x + c.radius) / w, y: (c.y + c.radius) / h)
        } else {
            // A layer draws its gradient in a square and stretches that to its box, so colours that are across the line in
            // the square are not in a box longer than it is tall (135 degrees ran nearly along it). The line is given so
            // that they are once stretched: how fast the colours go along each side, in the square's own measure.
            let (from, to) = ends(size)
            let (dx, dy) = (to.x - from.x, to.y - from.y)
            let long = max(dx * dx + dy * dy, 0.0001)
            let (gx, gy) = (dx * w / long, dy * h / long)
            let fast = max(gx * gx + gy * gy, 0.0001)
            let (hx, hy) = (gx / fast / 2, gy / fast / 2)
            layer.type = .axial
            layer.startPoint = CGPoint(x: 0.5 - hx, y: 0.5 - hy)
            layer.endPoint = CGPoint(x: 0.5 + hx, y: 0.5 + hy)
        }
    }

    /// Drawn over a box of `size` at the context's own corner.
    func draw(_ context: CGContext, _ size: CGSize) {
        guard let space = CGColorSpace(name: CGColorSpace.sRGB),
              let g = CGGradient(colorsSpace: space, colors: colours as CFArray, locations: places) else { return }
        let past: CGGradientDrawingOptions = [.drawsBeforeStartLocation, .drawsAfterEndLocation]
        if let c = circle {
            let middle = CGPoint(x: c.x, y: c.y)
            context.drawRadialGradient(g, startCenter: middle, startRadius: 0, endCenter: middle, endRadius: c.radius,
                                       options: past)
        } else {
            let (from, to) = ends(size)
            context.drawLinearGradient(g, start: from, end: to, options: past)
        }
    }
}

/// How far a scroll's ends fade to clear: its left and right where `across`, else its top and bottom.
struct EndFade: Equatable {
    let across: Bool
    let start: CGFloat
    let end: CGFloat

    /// Given to a mask over `size`.
    func give(_ layer: CAGradientLayer, _ size: CGSize) {
        let length = max(1, across ? size.width : size.height)
        let (clear, shown) = (UIColor.clear.cgColor, UIColor.black.cgColor)
        var colours: [CGColor] = []
        var places: [CGFloat] = []
        if start > 0 { colours.append(clear); places.append(0) }
        colours.append(shown); places.append(min(1, start / length))
        // (ends that would meet do so, the start's whole)
        colours.append(shown); places.append(min(1, max(start / length, 1 - end / length)))
        if end > 0 { colours.append(clear); places.append(1) }
        layer.type = .axial
        layer.colors = colours
        layer.locations = places.map { NSNumber(value: Double($0)) }
        layer.startPoint = across ? CGPoint(x: 0, y: 0.5) : CGPoint(x: 0.5, y: 0)
        layer.endPoint = across ? CGPoint(x: 1, y: 0.5) : CGPoint(x: 0.5, y: 1)
    }
}

/// What is under it blurred, as it moves: UIKit's own blur, which has one strength, held part of the way to it by an
/// animation that is never let run. The tint and the grey UIKit lays over its blur are hidden, as CSS has neither.
///
/// UIKit blurs nothing behind a view that is see-through as a whole (`opacity` under 1) or masked, or in one.
final class FrostView: UIVisualEffectView, RuntimeOwn {
    /// How strong UIKit's blur is when whole: the gaussian's deviation, in points, as measured over a hard edge. Held part
    /// of the way, it is that part of it.
    #if os(tvOS)
    private static let whole: CGFloat = 87
    #else
    private static let whole: CGFloat = 30
    #endif
    private static func share(_ deviation: CGFloat) -> CGFloat { min(0.999, max(0, deviation / whole)) }
    private var part: CGFloat = 0
    private var held: UIViewPropertyAnimator? = nil
    private var back: NSObjectProtocol? = nil

    init(_ deviation: CGFloat) {
        super.init(effect: nil)
        part = FrostView.share(deviation)
        isUserInteractionEnabled = false
        clipsToBounds = true
        // (the system finishes an animation held like this as the app goes away)
        back = NotificationCenter.default.addObserver(forName: UIApplication.willEnterForegroundNotification, object: nil,
                                                      queue: .main) { [weak self] _ in self?.hold() }
    }
    required init?(coder: NSCoder) { return nil }

    deinit {
        if let b = back { NotificationCenter.default.removeObserver(b) }
        // (an animation let go while it is held is a fault)
        held?.stopAnimation(true)
    }

    /// Blurred by a gaussian of `deviation`, in points.
    func blur(_ deviation: CGFloat) {
        let wanted = FrostView.share(deviation)
        if wanted == part { return }
        part = wanted
        if let h = held { h.fractionComplete = part } else { hold() }
    }

    private func hold() {
        held?.stopAnimation(true)
        held = nil
        effect = nil
        guard part > 0, window != nil else { return }
        let animation = UIViewPropertyAnimator(duration: 1, curve: .linear) { [weak self] in
            self?.effect = UIBlurEffect(style: .light)
        }
        animation.pausesOnCompletion = true
        animation.fractionComplete = part
        held = animation
        // the blur is the first view in it, its tint what lies between that and what the view itself would hold
        if let first = subviews.first, first !== contentView {
            for tint in subviews.dropFirst() where tint !== contentView { tint.isHidden = true }
        }
    }

    override func didMoveToWindow() {
        super.didMoveToWindow()
        hold()
    }
}

/// A view that keeps its look itself and draws it as it is laid out (`Look.apply`, from its layoutSubviews).
protocol Looked: UIView {
    var look: Look? { get set }
}

private var lookKey: UInt8 = 0

/// The look of `v`, or nil where nothing of it was ever set.
func lookIf(_ v: UIView) -> Look? {
    if let own = v as? Looked { return own.look }
    return objc_getAssociatedObject(v, &lookKey) as? Look
}

/// The look of `v`, made as something of it is first set.
func lookOf(_ v: UIView) -> Look {
    if let known = lookIf(v) { return known }
    let made = Look(v)
    if let own = v as? Looked { own.look = made }
    else { objc_setAssociatedObject(v, &lookKey, made, .OBJC_ASSOCIATION_RETAIN_NONATOMIC) }
    return made
}

/// How one view's box looks, and the layers that draw it, under what the view holds: its shadows, its ground again over
/// them (a view's own ground is drawn under every layer in it), its gradient, then its edge. A label draws its gradient
/// and its edge with its words (`paint`), which are its own layer's: a layer in it would lie over them.
///
/// A view that cuts what it holds to its box cuts its own shadow and ring too, in UIKit, where the web draws them whole.
/// So where a view has both, what it holds goes into a view of its own inside it (`inner`), which does the cutting. A
/// picture is cut to its corners the same way (PictureView.face).
final class Look {
    unowned let view: UIView
    var radius: CGFloat = 0
    var edgeWidth: CGFloat = 0
    var edgeColour: UIColor? = nil
    var shadows: [BoxShadow] = []
    var ring: BoxRing? = nil
    var wash: Wash? = nil
    /// How much of all it draws shows, by a gradient's cover, or by its ends' fade, which is the same mask on the web.
    var mask: Wash? = nil
    var fade: EndFade? = nil
    /// How much darker it is drawn, from 0 to 1.
    var darkened: CGFloat = 0
    /// How far what is behind it is blurred, and how far all it draws is: a gaussian's deviation, in the app's units.
    var behind: CGFloat = 0
    var blurred: CGFloat = 0

    /// What holds the view's children where the view cannot cut them itself.
    private(set) var inner: UIView? = nil
    private var shades: [CALayer] = []
    private var ground: CALayer? = nil
    private var graded: CAGradientLayer? = nil
    private var edge: CALayer? = nil
    private var ringed: CALayer? = nil
    private var masking: CAGradientLayer? = nil
    private var dark: CALayer? = nil
    private var glass: FrostView? = nil
    private(set) var haze: FrostView? = nil
    /// The layers under what the view holds, in the order they lie in it now.
    private var placed: [CALayer] = []
    private weak var placedIn: UIView? = nil
    private let laidOut: Bool
    private var owed = false

    init(_ view: UIView) {
        self.view = view
        laidOut = view is Looked
    }

    var edged: Bool { edgeWidth > 0 && edgeColour != nil }

    /// Something of it was set: drawn as the view is next laid out, once for all that is set by then. A view that is no
    /// `Looked` (a player, a page) has it once the turn is over.
    func changed() {
        if laidOut { view.setNeedsLayout(); return }
        if owed { return }
        owed = true
        DispatchQueue.main.async { [weak self] in
            self?.owed = false
            self?.apply()
        }
    }

    /// The layers made, placed and coloured as the view stands: at its size, over its ground.
    func apply() {
        // (the root holds the app's units, drawn UI.scale times larger: uiSetRootScale)
        var size = view.bounds.size
        if view === UI.root {
            let scale = CGFloat(max(0.01, UI.scale))
            size = CGSize(width: size.width / scale, height: size.height / scale)
        }
        let box = CGRect(origin: .zero, size: size)
        let corner = cornerWithin(radius, size)
        cut(box, corner)
        let label = view as? OutlinedLabel
        if let l = label, edged || wash != nil { l.setNeedsDisplay() }
        // (a label's words and a picture are the view's own layer, so nothing is drawn between its ground and them: its
        // shadow is cut out where its box is)
        let solid = label == nil && !(view is PictureView) && (view.backgroundColor?.cgColor.alpha ?? 0) >= 1
        drawGlass(box, corner)
        // what hides the shadows where the box is: its ground drawn again over them, or a gradient clear nowhere
        drawShadows(box, corner, solid || (label == nil && !(view is PictureView) && wash?.solid == true))
        var under: [CALayer] = Array(shades.reversed())
        if solid && !shades.isEmpty {
            let layer = ground ?? stillLayer(CALayer())
            ground = layer
            layer.frame = box
            layer.cornerRadius = corner
            layer.backgroundColor = view.backgroundColor?.cgColor
            under.append(layer)
        } else if let layer = ground {
            layer.removeFromSuperlayer()
            ground = nil
        }
        if let g = glass { under.append(g.layer) }
        if let w = wash, label == nil {
            let layer = graded ?? stillLayer(CAGradientLayer())
            graded = layer
            layer.frame = box
            layer.cornerRadius = corner
            w.give(layer, size)
            under.append(layer)
        } else if let layer = graded {
            layer.removeFromSuperlayer()
            graded = nil
        }
        if edged && label == nil {
            let layer = edge ?? stillLayer(CALayer())
            edge = layer
            layer.frame = box
            layer.cornerRadius = corner
            layer.borderWidth = edgeWidth
            layer.borderColor = edgeColour?.cgColor
            under.append(layer)
        } else if let layer = edge {
            layer.removeFromSuperlayer()
            edge = nil
        }
        stack(under)
        drawRing(box, corner)
        drawMask(box)
        drawDark(box, corner)
    }

    /// What is behind it blurred, under all it draws but its ground, whose even colour a blur leaves as it is; and what
    /// it draws blurred, by the same over the top of it, kept to its box.
    private func drawGlass(_ box: CGRect, _ corner: CGFloat) {
        func frosted(_ pane: FrostView?, _ much: CGFloat, _ put: (FrostView) -> Void) -> FrostView? {
            if much <= 0 {
                pane?.removeFromSuperview()
                return nil
            }
            let made = pane ?? FrostView(much * CGFloat(UI.scale))
            made.frame = box
            made.layer.cornerRadius = corner
            if pane == nil { put(made) }
            made.blur(much * CGFloat(UI.scale))
            return made
        }
        guard let node = view as? NodeView else { return }
        let was = glass
        glass = frosted(glass, behind) { node.insertSubview($0, at: 0) }
        // (the layers under what the view holds go in again in their order, with it or without)
        if glass !== was { placed = [] }
        haze = frosted(haze, blurred) { node.addSubview($0) }
    }

    private func drawMask(_ box: CGRect) {
        if mask == nil && fade == nil {
            if masking != nil { view.layer.mask = nil }
            masking = nil
            return
        }
        let layer = masking ?? stillLayer(CAGradientLayer())
        layer.frame = box
        if let f = fade { f.give(layer, box.size) } else { mask?.give(layer, box.size) }
        if masking == nil {
            masking = layer
            view.layer.mask = layer
        }
    }

    /// Black laid over what is drawn, as much as it is darkened by, which is what multiplying its colours comes to where
    /// it is solid: a picture, by its own shape where it is clear in places, and a box with a solid ground. Any other
    /// box is left as it is, as on Android: black over it would darken what shows through.
    private func drawDark(_ box: CGRect, _ corner: CGFloat) {
        let picture = (view as? PictureView)?.image?.cgImage
        if darkened <= 0 || (picture == nil && (view.backgroundColor?.cgColor.alpha ?? 0) < 1) {
            dark?.removeFromSuperlayer()
            dark = nil
            return
        }
        let layer = dark ?? stillLayer(CALayer())
        layer.frame = box
        layer.cornerRadius = corner
        layer.backgroundColor = UIColor.black.withAlphaComponent(min(1, darkened)).cgColor
        let whole: [CGImageAlphaInfo] = [.none, .noneSkipFirst, .noneSkipLast]
        if let p = picture, !whole.contains(p.alphaInfo), (view.backgroundColor?.cgColor.alpha ?? 0) < 1 {
            let shape = layer.mask ?? stillLayer(CALayer())
            shape.frame = box
            shape.contents = p
            layer.mask = shape
        } else { layer.mask = nil }
        if dark == nil {
            dark = layer
            layer.zPosition = 1
            view.layer.addSublayer(layer)
        }
    }

    /// A label's gradient and edge, under its words (OutlinedLabel.drawText).
    func paint(_ context: CGContext) {
        if wash == nil && !edged { return }
        let box = CGRect(origin: .zero, size: view.bounds.size)
        let corner = cornerWithin(radius, box.size)
        context.saveGState()
        context.addPath(roundedBox(box, corner))
        context.clip()
        wash?.draw(context, box.size)
        if edged, let colour = edgeColour {
            context.setStrokeColor(colour.cgColor)
            context.setLineWidth(edgeWidth)
            context.addPath(roundedBox(box.insetBy(dx: edgeWidth / 2, dy: edgeWidth / 2), max(0, corner - edgeWidth / 2)))
            context.strokePath()
        }
        context.restoreGState()
    }

    /// The view's corners, and what it holds cut to its box where it is to be.
    private func cut(_ box: CGRect, _ corner: CGFloat) {
        let outside = !shadows.isEmpty || ring != nil
        if let node = view as? NodeView {
            if inner == nil && ((outside && node.clips) || blurred > 0) { hold(node) }
            if let holder = inner {
                holder.frame = box
                holder.layer.cornerRadius = corner
                holder.clipsToBounds = node.clips
                node.clipsToBounds = false
            } else {
                node.clipsToBounds = node.clips
            }
        } else if let picture = view as? PictureView {
            // (an edge and a gradient lie under the picture, as a browser draws an <img>'s)
            if picture.face == nil && (edged || wash != nil || (outside && corner > 0)) { picture.hold() }
            if let face = picture.face {
                face.frame = box
                face.layer.cornerRadius = corner
                face.clipsToBounds = corner > 0
                picture.clipsToBounds = false
            } else {
                picture.clipsToBounds = corner > 0
            }
        } else if !laidOut && corner > 0 {
            view.clipsToBounds = true
        }
        view.layer.cornerRadius = corner
    }

    /// What the view holds moved into a view of its own, where it goes from now on (uiAppend).
    private func hold(_ node: NodeView) {
        let holder = UIView(frame: node.bounds)
        let held = node.subviews
        if let pane = haze { node.insertSubview(holder, belowSubview: pane) } else { node.addSubview(holder) }
        for child in held where !(child is FrostView) { holder.addSubview(child) }
        if let f = node.figures { holder.layer.insertSublayer(f.host, at: 0) }
        inner = holder
    }

    /// A layer a shadow. Over a solid ground drawn again each lies whole under it; else the box is cut out of each, as
    /// CSS draws no shadow where the box is, which would show through it.
    private func drawShadows(_ box: CGRect, _ corner: CGFloat, _ solid: Bool) {
        while shades.count > shadows.count { shades.removeLast().removeFromSuperlayer() }
        while shades.count < shadows.count { shades.append(stillLayer(CALayer())) }
        for (layer, shadow) in zip(shades, shadows) {
            layer.frame = box
            let grown = box.insetBy(dx: -shadow.spread, dy: -shadow.spread)
            if grown.isNull || grown.width <= 0 || grown.height <= 0 {
                layer.shadowOpacity = 0
                continue
            }
            layer.shadowPath = roundedBox(grown, corner > 0 ? corner + shadow.spread : 0)
            layer.shadowColor = shadow.colour.withAlphaComponent(1).cgColor
            layer.shadowOpacity = Float(shadow.colour.cgColor.alpha)
            layer.shadowOffset = CGSize(width: shadow.x, height: shadow.y)
            // (CSS's blur is twice the gaussian's deviation, which is what a layer's radius is)
            layer.shadowRadius = shadow.blur / 2
            if solid { layer.mask = nil; continue }
            let cutOut = (layer.mask as? CAShapeLayer) ?? stillLayer(CAShapeLayer())
            let reach = shadow.blur * 1.5 + abs(shadow.spread) + max(abs(shadow.x), abs(shadow.y)) + 2
            let path = CGMutablePath()
            path.addRect(box.insetBy(dx: -reach, dy: -reach))
            path.addPath(roundedBox(box, corner))
            cutOut.frame = box
            cutOut.fillRule = .evenOdd
            cutOut.path = path
            layer.mask = cutOut
        }
    }

    /// The ring outside the box, its corner grown with it, over what the view holds.
    private func drawRing(_ box: CGRect, _ corner: CGFloat) {
        guard let asked = ring else {
            ringed?.removeFromSuperlayer()
            ringed = nil
            return
        }
        let layer = ringed ?? stillLayer(CALayer())
        let out = asked.offset + asked.width
        layer.frame = box.insetBy(dx: -out, dy: -out)
        layer.cornerRadius = corner > 0 ? corner + out : 0
        layer.borderWidth = asked.width
        layer.borderColor = asked.colour.cgColor
        if ringed == nil {
            ringed = layer
            layer.zPosition = 2
            view.layer.addSublayer(layer)
        }
    }

    /// `under` the first layers in the view, in this order, under those of the views it holds.
    private func stack(_ under: [CALayer]) {
        // the root's are in the view under it, where there is one, with its ground (EdgeGround)
        let into: UIView = view === UI.root ? EdgeGround.view ?? view : view
        if placedIn === into && under.elementsEqual(placed, by: { $0 === $1 }) { return }
        placed = under
        placedIn = into
        // (a view's own layer among them, the blur of what is behind, stays where UIKit has put it, the rest about it)
        var below: CALayer? = nil
        for layer in under {
            if layer !== glass?.layer {
                if let b = below { into.layer.insertSublayer(layer, above: b) } else { into.layer.insertSublayer(layer, at: 0) }
            }
            below = layer
        }
    }
}

// MARK: - what the program sets

/// Corners rounded by `radius`: the ground's, the edge's and the shadows', a picture's, and what the node holds where it
/// cuts that to its box (uiSetClip). What it holds is never cut by this alone, as CSS's border-radius does not.
func uiSetRadius(_ node: V, _ radius: V) -> V {
    guard let v = view(node) else { return .vNull }
    let r = CGFloat(max(0, rtDouble(radius)))
    if r == 0 && lookIf(v) == nil { return .vNull }
    let look = lookOf(v)
    if look.radius == r { return .vNull }
    look.radius = r
    look.changed()
    return .vNull
}

/// An edge `width` wide in `hex` inside the node's box, over its ground and under what it holds, or none for "".
func uiSetBorder(_ node: V, _ width: V, _ hex: V) -> V {
    guard let v = view(node) else { return .vNull }
    let s = rtS(hex)
    let wide = s.isEmpty ? 0 : CGFloat(max(0, dbl(width)))
    if wide == 0 && lookIf(v)?.edged != true { return .vNull }
    let look = lookOf(v)
    look.edgeWidth = wide
    look.edgeColour = wide > 0 ? uiColor(s) : nil
    // (a label draws its own with its words)
    if wide == 0 && v is OutlinedLabel { v.setNeedsDisplay() }
    look.changed()
    return .vNull
}

/// The shadows under the node's box, the first on top: "x y blur spread #rrggbbaa" each, joined by ";" (Shadow.encode),
/// or none for "".
func uiSetShadows(_ node: V, _ layers: V) -> V {
    guard let v = view(node) else { return .vNull }
    let shadows: [BoxShadow] = rtS(layers).split(separator: ";").compactMap { layer in
        let parts = layer.split(separator: " ").map(String.init)
        guard parts.count == 5 else { return nil }
        let n = parts.prefix(4).map { CGFloat(Double($0) ?? 0) }
        return BoxShadow(x: n[0], y: n[1], blur: max(0, n[2]), spread: n[3], colour: uiColor(parts[4]))
    }
    if shadows.isEmpty && lookIf(v) == nil { return .vNull }
    let look = lookOf(v)
    if look.shadows == shadows { return .vNull }
    look.shadows = shadows
    look.changed()
    return .vNull
}

/// A ring `width` wide in `hex`, `offset` outside the node's box (2.5 and 2 where negative, as on the web), or none for
/// "".
func uiSetFocusRing(_ node: V, _ hex: V, _ width: V, _ offset: V) -> V {
    guard let v = view(node) else { return .vNull }
    let s = rtS(hex)
    if s.isEmpty && lookIf(v) == nil { return .vNull }
    let look = lookOf(v)
    let wide = dbl(width) < 0 ? 2.5 : dbl(width)
    let out = dbl(offset) < 0 ? 2.0 : dbl(offset)
    look.ring = s.isEmpty || wide <= 0 ? nil : BoxRing(colour: uiColor(s), width: CGFloat(wide), offset: CGFloat(out))
    look.changed()
    return .vNull
}

/// A gradient over the node's whole box, on its ground: at `angle` degrees as CSS has it where `radius` is negative, else
/// round a circle `radius` about `x`, `y`; none for "" stops.
func uiSetGradient(_ node: V, _ angle: V, _ x: V, _ y: V, _ radius: V, _ stops: V) -> V {
    guard let v = view(node) else { return .vNull }
    let wash = Wash(rtS(stops), angle: dbl(angle), x: dbl(x), y: dbl(y), radius: dbl(radius))
    if wash == nil && lookIf(v)?.wash == nil { return .vNull }
    let look = lookOf(v)
    look.wash = wash
    if wash == nil { v.setNeedsDisplay() }
    look.changed()
    return .vNull
}

/// A label's letters painted with a gradient over its box, or in their own colour again for "".
func uiSetTextGradient(_ node: V, _ angle: V, _ stops: V) -> V {
    guard let l = view(node) as? OutlinedLabel else { return .vNull }
    l.inkWash = Wash(rtS(stops), angle: dbl(angle), x: 0, y: 0, radius: -1)
    // (a label of one colour may be kept as shades of it alone)
    if l.inkWash != nil { l.layer.contentsFormat = .RGBA8Uint }
    l.setNeedsDisplay()
    return .vNull
}

/// How much of the node shows, all it holds with it, by the cover of a gradient over its box (uiSetGradient's), or whole
/// for "".
func uiSetMask(_ node: V, _ angle: V, _ x: V, _ y: V, _ radius: V, _ stops: V) -> V {
    guard let v = view(node) else { return .vNull }
    let mask = Wash(rtS(stops), angle: dbl(angle), x: dbl(x), y: dbl(y), radius: dbl(radius))
    if mask == nil && lookIf(v)?.mask == nil { return .vNull }
    let look = lookOf(v)
    look.mask = mask
    look.changed()
    return .vNull
}

/// The node's ends faded to clear over `start` and `end`, its left and right where `horizontal`, else its top and bottom;
/// neither for 0 and 0.
func uiSetEdgeFade(_ node: V, _ horizontal: V, _ start: V, _ end: V) -> V {
    guard let v = view(node) else { return .vNull }
    let (from, to) = (CGFloat(max(0, dbl(start))), CGFloat(max(0, dbl(end))))
    let fade = from > 0 || to > 0 ? EndFade(across: rtB(horizontal), start: from, end: to) : nil
    if fade == lookIf(v)?.fade { return .vNull }
    let look = lookOf(v)
    look.fade = fade
    look.changed()
    return .vNull
}

/// The node drawn `share` darker, from 0 to 1.
func uiSetDarken(_ node: V, _ share: V) -> V {
    guard let v = view(node) else { return .vNull }
    let much = CGFloat(max(0, dbl(share)))
    if much == (lookIf(v)?.darkened ?? 0) { return .vNull }
    let look = lookOf(v)
    look.darkened = much
    look.changed()
    return .vNull
}

/// What is behind the node blurred by a gaussian of deviation `radius`, what it holds sharp; or not, for 0.
func uiSetBackdropBlur(_ node: V, _ radius: V) -> V {
    guard let v = view(node) as? NodeView else { return .vNull }
    let r = CGFloat(max(0, dbl(radius)))
    if r == (v.look?.behind ?? 0) { return .vNull }
    let look = lookOf(v)
    look.behind = r
    look.changed()
    return .vNull
}

// MARK: - drawings

/// A drawing's figures (everyui.draw.Drawing), a shape layer each, kept and changed as the figures are, in a layer over
/// the view's ground and under what it holds.
final class Figures {
    let host: CALayer = stillLayer(CALayer())
    var shapes: [CAShapeLayer] = []
}

/// The drawing's figure `index`: its path's steps by `kinds` (a letter each: M, L, C, Z) over `values`, filled in `fill`
/// and stroked in `stroke` `width` wide, neither for "", by the even-odd rule or the non-zero one.
func uiFigure(_ node: V, _ index: V, _ kinds: V, _ values: V, _ fill: V, _ stroke: V, _ width: V, _ evenOdd: V) -> V {
    guard let v = view(node) as? NodeView else { return .vNull }
    let figures = v.figures ?? Figures()
    if v.figures == nil {
        v.figures = figures
        v.holder.layer.addSublayer(figures.host)
    }
    let at = Int(dbl(index))
    while figures.shapes.count <= at {
        let made = stillLayer(CAShapeLayer())
        // (SVG's own corners and ends)
        made.miterLimit = 4
        figures.host.addSublayer(made)
        figures.shapes.append(made)
    }
    let shape = figures.shapes[at]
    let n = rtItems(values).map { CGFloat(dbl($0)) }
    let path = CGMutablePath()
    var i = 0
    for kind in rtS(kinds) {
        if kind == "M", i + 2 <= n.count {
            path.move(to: CGPoint(x: n[i], y: n[i + 1]))
            i += 2
        } else if kind == "L", i + 2 <= n.count {
            path.addLine(to: CGPoint(x: n[i], y: n[i + 1]))
            i += 2
        } else if kind == "C", i + 6 <= n.count {
            path.addCurve(to: CGPoint(x: n[i + 4], y: n[i + 5]), control1: CGPoint(x: n[i], y: n[i + 1]),
                          control2: CGPoint(x: n[i + 2], y: n[i + 3]))
            i += 6
        } else if kind == "Z" { path.closeSubpath() }
    }
    let (filled, stroked) = (rtS(fill), rtS(stroke))
    shape.path = path
    shape.fillColor = filled.isEmpty ? nil : uiColor(filled).cgColor
    shape.strokeColor = stroked.isEmpty ? nil : uiColor(stroked).cgColor
    shape.lineWidth = CGFloat(dbl(width))
    shape.fillRule = rtB(evenOdd) ? .evenOdd : .nonZero
    return .vNull
}

/// The drawing left with `count` figures.
func uiFigures(_ node: V, _ count: V) -> V {
    guard let figures = (view(node) as? NodeView)?.figures else { return .vNull }
    while figures.shapes.count > Int(dbl(count)) { figures.shapes.removeLast().removeFromSuperlayer() }
    return .vNull
}

// MARK: - motion

/// A node's motions stopped: it is as the node has it.
func uiMotionStop(_ node: V) -> V {
    guard let layer = view(node)?.layer else { return .vNull }
    for key in layer.animationKeys() ?? [] where key.hasPrefix("everyui.motion.") { layer.removeAnimation(forKey: key) }
    return .vNull
}

/// One property of a node moved through its keys over `seconds`, again and again, `delay` seconds from now, by Core
/// Animation, which computes its frames off the app's thread and none of what is not seen (everyui.motion.Track): `at`
/// the keys' places in the cycle, `a` and `b` their values. A position and a turn are added to the node's own, a size
/// is its own times the key's, an opacity is in its place, as the web has them.
func uiMotion(_ node: V, _ index: V, _ property: V, _ seconds: V, _ delay: V, _ at: V, _ a: V, _ b: V) -> V {
    guard let v = view(node) else { return .vNull }
    var (times, first, second) = (rtItems(at).map(dbl), rtItems(a).map(dbl), rtItems(b).map(dbl))
    guard let start = times.first, let end = times.last, first.count == times.count, second.count == times.count,
          dbl(seconds) > 0 else { return .vNull }
    // (Core Animation wants a key at each end of the cycle)
    if start > 0 { times.insert(0, at: 0); first.insert(first[0], at: 0); second.insert(second[0], at: 0) }
    if end < 1 { times.append(1); first.append(first[first.count - 1]); second.append(second[second.count - 1]) }
    let named = "everyui.motion." + rtS(index)
    func run(_ path: String, _ values: [Any], _ added: Bool, _ key: String) {
        let motion = CAKeyframeAnimation(keyPath: path)
        motion.values = values
        motion.keyTimes = times.map { NSNumber(value: $0) }
        motion.calculationMode = .linear
        motion.duration = dbl(seconds)
        motion.repeatCount = .infinity
        motion.isAdditive = added
        // (kept while the app is away, so it goes on as it comes back)
        motion.isRemovedOnCompletion = false
        if dbl(delay) > 0 { motion.beginTime = v.layer.convertTime(CACurrentMediaTime(), from: nil) + dbl(delay) }
        v.layer.add(motion, forKey: key)
    }
    switch rtS(property) {
    case "position":
        run("position", zip(first, second).map { NSValue(cgPoint: CGPoint(x: $0, y: $1)) }, true, named)
    case "rotation": run("transform.rotation.z", first.map { NSNumber(value: $0) }, true, named)
    case "opacity": run("opacity", first.map { NSNumber(value: $0) }, false, named)
    default:
        let own = geo(v).scale
        run("transform.scale.x", first.map { NSNumber(value: $0 * own) }, false, named)
        run("transform.scale.y", second.map { NSNumber(value: $0 * own) }, false, named + ".y")
    }
    return .vNull
}

// MARK: - words

/// One run of a paragraph's words and how it is drawn, where that is not as the paragraph is (everyui.text.TextRun).
struct WordRun {
    let words: String
    /// A face of its own: its file, weight, size (0 the paragraph's) and whether its letters are to be slanted.
    let faced: Bool
    let file: String
    let weight: Int
    let size: Double
    let slanted: Bool
    let ink: UIColor?
    /// What is behind its letters, and the line under a passage's.
    let ground: UIColor?
    let line: UIColor?
    let struck: Bool
    let underlined: Bool
    let kern: CGFloat?
    /// The address of a picture drawn in place of its words.
    let picture: String
    /// Where a tap on it goes, and what it says of that to VoiceOver.
    let href: String
    let title: String
    /// What it is when it is copied: b bold, i slanted, s struck, c code.
    let marks: String
    /// Its ground is a code word's, rounded and a little wider than its letters, and not a passage's.
    let boxed: Bool
}

/// How many strings a run is given as (RenderNode.setRuns).
let wordRunFields = 17

func wordRuns(_ fields: V) -> [WordRun] {
    let all = rtItems(fields).map(rtS)
    func colour(_ hex: String) -> UIColor? { hex.isEmpty ? nil : uiColor(hex) }
    return stride(from: 0, to: all.count - wordRunFields + 1, by: wordRunFields).map { i in
        WordRun(words: all[i], faced: all[i + 1] == "1", file: all[i + 2], weight: Int(Double(all[i + 3]) ?? 400),
                size: Double(all[i + 4]) ?? 0, slanted: all[i + 5] == "1", ink: colour(all[i + 6]),
                ground: colour(all[i + 7]), line: colour(all[i + 8]), struck: all[i + 9] == "1",
                underlined: all[i + 10] == "1", kern: Double(all[i + 11]).map { CGFloat($0) }, picture: all[i + 12],
                href: all[i + 13], title: all[i + 14], marks: all[i + 15], boxed: all[i + 16] == "1")
    }
}

/// How big a run's picture is, a square, in times the size of its letters (TextRun.pictureEm), and how far under their
/// line it reaches.
let runPictureEm: CGFloat = 1.25
let runPictureDrop: CGFloat = 0.3

/// The paragraph's words, each run in its own look over `base`, the paragraph's, whose face is `face`. `picture` has the
/// pictures that have come, by their addresses.
func styledWords(_ runs: [WordRun], _ base: [NSAttributedString.Key: Any], _ face: UIFont,
                 _ picture: (String) -> UIImage?) -> NSAttributedString {
    let all = NSMutableAttributedString()
    var boxes: [(NSRange, CGFloat)] = []
    for run in runs {
        var look = base
        var own = face
        if run.faced {
            own = font(run.file, run.weight, run.size > 0 ? run.size : Double(face.pointSize))
            if run.slanted { own = italicOf(own) }
            look[.font] = own
        }
        if let c = run.ink { look[.foregroundColor] = c }
        let from = all.length
        if let c = run.ground {
            if run.boxed { look[.wordBox] = WordBox(c, own.pointSize) } else { look[.backgroundColor] = c }
        }
        if run.struck { look[.strikethroughStyle] = NSUnderlineStyle.single.rawValue }
        if run.underlined { look[.underlineStyle] = NSUnderlineStyle.single.rawValue }
        if let c = run.line {
            look[.underlineStyle] = NSUnderlineStyle.thick.rawValue
            look[.underlineColor] = c
        }
        // (a spacing of none is left out, as the paragraph's is: UIKit takes one of 0 for letters not to be kerned)
        if let k = run.kern { look[.kern] = k == 0 ? nil : k }
        if run.picture.isEmpty {
            all.append(NSAttributedString(string: run.words, attributes: look))
        } else {
            let side = own.pointSize * runPictureEm
            let held = NSTextAttachment()
            // (an empty one until it comes, where UIKit draws a sheet of paper for none)
            held.image = picture(run.picture) ?? UIImage()
            held.bounds = CGRect(x: 0, y: -own.pointSize * runPictureDrop, width: side, height: side)
            held.accessibilityLabel = run.words
            let shown = NSMutableAttributedString(attachment: held)
            shown.addAttributes(look, range: NSRange(location: 0, length: shown.length))
            all.append(shown)
        }
        if run.ground != nil && run.boxed && all.length > from {
            boxes.append((NSRange(location: from, length: all.length - from), own.pointSize * WordBox.side))
        }
    }
    for (range, side) in boxes { WordBox.makeRoom(all, range, side) }
    return all
}

/// `image` whole in the middle of a square `side` pixels across.
func squared(_ image: UIImage, _ side: CGFloat) -> UIImage {
    let format = UIGraphicsImageRendererFormat()
    format.scale = 1
    format.opaque = false
    let box = CGSize(width: max(1, side), height: max(1, side))
    let (w, h) = (max(image.size.width, 1), max(image.size.height, 1))
    let scale = min(box.width / w, box.height / h)
    return UIGraphicsImageRenderer(size: box, format: format).image { _ in
        image.draw(in: CGRect(x: (box.width - w * scale) / 2, y: (box.height - h * scale) / 2, width: w * scale,
                              height: h * scale))
    }
}

/// A label's words as runs, each in its own look, in place of the words it had (uiSetText puts plain words back).
func uiSetRuns(_ node: V, _ fields: V) -> V {
    guard let l = view(node) as? OutlinedLabel else { return .vNull }
    l.give(wordRuns(fields))
    place(l, geo(l))
    return .vNull
}

/// A tab's stops in a label's or a field's words this many columns of its face apart; 0, the face's own.
func uiSetTabSize(_ node: V, _ columns: V) -> V {
    if fieldTabs(view(node), max(0, Int(dbl(columns)))) { return .vNull }
    guard let l = view(node) as? OutlinedLabel else { return .vNull }
    l.tabColumns = max(0, Int(dbl(columns)))
    place(l, geo(l))
    return .vNull
}

/// A variable face's axes: `optical` "auto" for letters cut for their size, "none" for the face's own, "" for neither
/// said, and `variations` as CSS writes them (`"wght" 450, "GRAD" 0`). On a face that has them; the face is set again.
func uiSetFontAxes(_ node: V, _ optical: V, _ variations: V) -> V {
    if fieldAxes(view(node), rtS(optical), fontAxes(rtS(variations))) { return .vNull }
    guard let l = view(node) as? OutlinedLabel else { return .vNull }
    l.optical = rtS(optical)
    l.variations = fontAxes(rtS(variations))
    l.font = l.axed(l.font)
    place(l, geo(l))
    return .vNull
}

/// An axis's number by its four letters.
func axisTag(_ name: String) -> Int { name.utf8.reduce(0) { $0 << 8 | Int($1) } }

func fontAxes(_ css: String) -> [Int: Double] {
    var all: [Int: Double] = [:]
    for part in css.split(separator: ",") {
        let words = part.split(whereSeparator: { " \"'".contains($0) }).map(String.init)
        if words.count == 2, words[0].utf8.count == 4, let value = Double(words[1]) { all[axisTag(words[0])] = value }
    }
    return all
}

/// `face` with its axes at what was asked, each within what the face has; as it is where it has none of them.
func axedFace(_ face: UIFont, _ optical: String, _ variations: [Int: Double]) -> UIFont {
    if optical.isEmpty && variations.isEmpty { return face }
    let axes = (CTFontCopyVariationAxes(face as CTFont) as? [[String: Any]]) ?? []
    var all = (CTFontCopyVariation(face as CTFont) as? [NSNumber: NSNumber]) ?? [:]
    var changed = false
    for axis in axes {
        func number(_ key: CFString) -> Double? { (axis[key as String] as? NSNumber)?.doubleValue }
        guard let tag = number(kCTFontVariationAxisIdentifierKey), let low = number(kCTFontVariationAxisMinimumValueKey),
              let high = number(kCTFontVariationAxisMaximumValueKey),
              let base = number(kCTFontVariationAxisDefaultValueKey) else { continue }
        var value = variations[Int(tag)]
        if value == nil && Int(tag) == axisTag("opsz") {
            value = optical == "auto" ? Double(face.pointSize) : optical == "none" ? base : nil
        }
        if let v = value {
            all[NSNumber(value: Int(tag))] = NSNumber(value: min(high, max(low, v)))
            changed = true
        }
    }
    if !changed { return face }
    let key = UIFontDescriptor.AttributeName(rawValue: kCTFontVariationAttribute as String)
    return UIFont(descriptor: face.fontDescriptor.addingAttributes([key: all]), size: face.pointSize)
}
