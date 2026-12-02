package everyui.image

import everyui.async.Task
import everyui.render.Platform
import everyui.spatial.Size

/** youi's `Image`: a loaded bitmap and its natural size. */
class Image(val source: String, val width: Double, val height: Double) {
  lazy val size: Size = Size(width, height)

  override def toString: String = "Image(" + width.toString + " x " + height.toString + ")"
}

object Image {
  lazy val empty: Image = new Image("", 0.0, 0.0)

  /** Load `source` (a site-absolute path, as in youi, a relative path to the app's own file, an address with a scheme
    * such as `https:`, `file:` or `data:`) and complete with its natural size: 0 by 0 where it cannot be had or
    * decoded. An SVG's is its own (its width and height, else its viewBox's); see CONSUMING.md for which formats each
    * platform draws. */
  def apply(source: String): Task[Image] = {
    val uri = address(source)
    Task.async[Image](done => Platform.loadImage(uri, (w, h) => done(new Image(uri, w, h))))
  }

  /** Where a picture at `source` is read from: an address with a scheme (`scheme`) as it is, anything else found as
    * the platform finds a path (`Platform.resolvePath`). */
  def address(source: String): String = if (scheme(source)) source else Platform.resolvePath(source)

  /** Whether `uri` begins with a URI scheme (RFC 3986: a letter, then letters, digits, `+`, `-` and `.`, then a
    * colon), as `https:`, `file:`, `data:`, `blob:`, `content:` and a Roku's `pkg:` and `tmp:` do: an address as it
    * is, not a path. At least two letters before the colon, so a Windows drive (`C:/`) is a path. Read a character
    * at a time. */
  def scheme(uri: String): Boolean = {
    var k = 0
    while (k < uri.length && schemeChar(uri.charAt(k), k == 0)) k += 1
    k > 1 && k < uri.length && uri.charAt(k) == ':'
  }

  private def schemeChar(c: Char, first: Boolean): Boolean =
    (c >= 'a' && c <= 'z') || (c >= 'A' && c <= 'Z') ||
      (!first && ((c >= '0' && c <= '9') || c == '+' || c == '-' || c == '.'))
}
