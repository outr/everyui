import Foundation
import UIKit
@_weakLinked import PDFKit

/// PDFs on an Apple TV (everyui.media.PdfView): PDFKit, which the tvOS SDK has, weakly linked (an older tvOS without it
/// shows none: `uiPdfAvailable` false). A document opened from its bytes (a number, or -1 damaged, -2 locked by a
/// password), its pages' sizes in points, a page drawn onto white as a PNG file of the app's own (its `file:` address,
/// which a picture shows) and let go, and a page's words with their boxes ("word\tleft\ttop\twidth\theight" a line
/// each, in points from the page's top left).
enum PdfDocs {
    static var open: [Int: PDFDocument] = [:]
    static var made = 0
}

func uiPdfAvailable() -> V { .vBool(NSClassFromString("PDFDocument") != nil) }

func uiPdfOpen(_ bytes: V) -> V {
    guard NSClassFromString("PDFDocument") != nil else { return .vInt(-1) }
    let data = Data(rtItems(bytes).map { UInt8(truncatingIfNeeded: Int(dbl($0))) })
    guard let doc = PDFDocument(data: data), doc.pageCount > 0 else { return .vInt(-1) }
    if doc.isLocked { return .vInt(-2) }
    PdfDocs.made += 1
    PdfDocs.open[PdfDocs.made] = doc
    return .vInt(PdfDocs.made)
}

func uiPdfPages(_ id: V) -> V { .vInt(PdfDocs.open[Int(dbl(id))]?.pageCount ?? 0) }

private func pdfPage(_ id: V, _ index: V) -> PDFPage? { PdfDocs.open[Int(dbl(id))]?.page(at: Int(dbl(index))) }

func uiPdfPageWidth(_ id: V, _ index: V) -> V { .vDbl(Double(pdfPage(id, index)?.bounds(for: .cropBox).width ?? 0)) }

func uiPdfPageHeight(_ id: V, _ index: V) -> V { .vDbl(Double(pdfPage(id, index)?.bounds(for: .cropBox).height ?? 0)) }

func uiPdfRender(_ id: V, _ index: V, _ scale: V) -> V {
    guard let page = pdfPage(id, index) else { return .vStr("") }
    let box = page.bounds(for: .cropBox)
    let s = CGFloat(dbl(scale))
    let format = UIGraphicsImageRendererFormat()
    format.scale = 1
    let image = UIGraphicsImageRenderer(size: CGSize(width: max(1, box.width * s), height: max(1, box.height * s)),
                                        format: format).image { ctx in
        UIColor.white.setFill()
        ctx.fill(CGRect(x: 0, y: 0, width: box.width * s, height: box.height * s))
        ctx.cgContext.translateBy(x: 0, y: box.height * s)
        ctx.cgContext.scaleBy(x: s, y: -s)
        ctx.cgContext.translateBy(x: -box.minX, y: -box.minY)
        page.draw(with: .cropBox, to: ctx.cgContext)
    }
    guard let png = image.pngData() else { return .vStr("") }
    let url = FileManager.default.temporaryDirectory.appendingPathComponent("everyui-pdf-\(UUID().uuidString).png")
    do { try png.write(to: url) } catch { return .vStr("") }
    return .vStr(url.absoluteString)
}

func uiPdfRelease(_ address: V) -> V {
    if let url = URL(string: rtS(address)), url.isFileURL { try? FileManager.default.removeItem(at: url) }
    return .vNull
}

func uiPdfWords(_ id: V, _ index: V) -> V {
    guard let page = pdfPage(id, index), let text = page.string else { return .vStr("") }
    let box = page.bounds(for: .cropBox)
    let chars = Array(text.utf16)
    var out = ""
    var i = 0
    func space(_ c: UInt16) -> Bool { c == 32 || c == 9 || c == 10 || c == 13 || c == 160 }
    while i < chars.count {
        while i < chars.count && space(chars[i]) { i += 1 }
        let start = i
        while i < chars.count && !space(chars[i]) { i += 1 }
        if i > start, let sel = page.selection(for: NSRange(location: start, length: i - start)) {
            let b = sel.bounds(for: page)
            let word = String(utf16CodeUnits: Array(chars[start..<i]), count: i - start)
            out += "\(word)\t\(Double(b.minX - box.minX))\t\(Double(box.maxY - b.maxY))\t\(Double(b.width))\t\(Double(b.height))\n"
        }
    }
    return .vStr(out)
}

func uiPdfClose(_ id: V) -> V {
    PdfDocs.open[Int(dbl(id))] = nil
    return .vNull
}
