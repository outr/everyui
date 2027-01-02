// everyui — the pictures among a label's words that move: a custom emoji of more than one frame (TextRun.image).
//
// The words are drawn once, the place of such a picture left empty, and the picture is an image view of its own in the
// label, laid where the words have it: played as any other is (PictureMotion, by the one PictureClock), so a frame is
// a layer's contents changed, and the label is neither drawn nor laid out again for it. A label not told to play from
// the start (Reduce Motion) has the first frame among its words, as it has a still picture.

import UIKit

extension Letters {
    /// The square the picture that is letter `at` is drawn in, in the label's box; nil for a letter.
    func square(_ at: Int) -> CGRect? {
        guard at < storage.length, let held = storage.attribute(.attachment, at: at, effectiveRange: nil) as? NSTextAttachment
            else { return nil }
        let glyph = manager.glyphIndexForCharacter(at: at)
        guard glyph < manager.numberOfGlyphs else { return nil }
        var line = NSRange(location: 0, length: 0)
        let fragment = manager.lineFragmentRect(forGlyphAt: glyph, effectiveRange: &line)
        let across = manager.boundingRect(forGlyphRange: NSRange(location: glyph, length: 1), in: container)
        // where the letters stand: as TextKit says of a letter of the line, or of the picture where it has none
        var foot = manager.location(forGlyphAt: glyph).y
        for g in line.location..<NSMaxRange(line) {
            let c = manager.characterIndexForGlyph(at: g)
            if c < storage.length, storage.attribute(.attachment, at: c, effectiveRange: nil) == nil, words.character(at: c) > 32 {
                foot = manager.location(forGlyphAt: g).y
                break
            }
        }
        return CGRect(x: across.minX, y: fragment.minY + foot + top - held.bounds.maxY, width: held.bounds.width,
                      height: held.bounds.height)
    }
}

extension OutlinedLabel {
    /// Whether the picture at `address` is drawn by a view of its own: it moves, and the words have been told to play.
    /// Words blurred, or painted with a gradient, are drawn whole, their pictures with them.
    func apart(_ address: String) -> Bool {
        played && hazed <= 0 && inkWash == nil && !address.isEmpty && movable.contains(address)
    }

    /// Each picture that moves put where the words have it now, and those the words no longer have taken away. Once the
    /// label is laid out.
    func placeMovers() {
        if movers.isEmpty && (!played || movable.isEmpty) { return }
        var were = movers
        var now: [PictureView] = []
        if runs.contains(where: { apart($0.picture) }) {
            let laid = laidLetters()
            for s in stretches() {
                guard let run = s.run, apart(run.picture), let square = laid.square(s.laid.location) else { continue }
                // (the same picture goes on as the words are given again: an answer streaming in)
                let iv: PictureView
                if let at = were.firstIndex(where: { $0.uri == run.picture }) { iv = were.remove(at: at) } else {
                    iv = PictureView()
                    iv.contentMode = .scaleAspectFit
                    iv.isUserInteractionEnabled = false
                    iv.isAccessibilityElement = false
                }
                if iv.superview !== self { addSubview(iv) }
                let g = Geo(x: Double(square.minX), y: Double(square.minY), w: Double(square.width), h: Double(square.height))
                let had = geo(iv)
                if had.x != g.x || had.y != g.y || had.w != g.w || had.h != g.h { place(iv, g) }
                showSource(iv, run.picture)
                if iv.playing != plays {
                    iv.playing = plays
                    iv.settle()
                }
                now.append(iv)
            }
        }
        movers = now
        for iv in were {
            iv.removeFromSuperview()
            showSource(iv, "")
            geoTable[ObjectIdentifier(iv)] = nil
        }
    }
}

/// Whether the pictures that move among a label's words do (RenderNode.setRunsPlaying): stopped, each stays at the
/// frame it has come to, and goes on from there.
func uiSetRunsPlaying(_ node: V, _ on: V) -> V {
    guard let l = view(node) as? OutlinedLabel else { return .vNull }
    l.plays = rtB(on)
    if l.plays && !l.played {
        l.played = true
        if !l.movable.isEmpty { l.restyle() }
    }
    for iv in l.movers {
        iv.playing = l.plays
        iv.settle()
    }
    return .vNull
}
