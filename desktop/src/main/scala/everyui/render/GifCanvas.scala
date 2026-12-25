package everyui.render

/** What a GIF's frames are drawn on, one over another: `pixels`, 0xAARRGGBB row by row, each frame put on it (`draw`)
  * once the one before has been left as it is, cleared, or taken back, as the file says of each. */
private[render] final class GifCanvas(file: GifFile, val pixels: Array[Int]) {
  // what was there before the frame drawn last, where that is to be taken back
  private var under: Array[Int] = null

  /** Frame `index` drawn, its own pixels `colours` (`GifFile.pixels`), over the one before it; the first on nothing. */
  def draw(index: Int, colours: Array[Int]): Unit = {
    if (index == 0) java.util.Arrays.fill(pixels, 0) else dispose(file.frames(index - 1))
    val frame = file.frames(index)
    under = if (frame.disposal == 3) pixels.clone() else null
    val right = math.min(frame.width, file.width - frame.left)
    val foot = math.min(frame.height, file.height - frame.top)
    var y = 0
    while (y < foot) {
      var from = y * frame.width
      var to = (frame.top + y) * file.width + frame.left
      var x = 0
      while (x < right) {
        val c = colours(from)
        if (c != 0) pixels(to) = c
        from += 1
        to += 1
        x += 1
      }
      y += 1
    }
  }

  private def dispose(frame: GifFrame): Unit =
    // (the first frame's canvas is the still's own copy: what was under it is nothing)
    if (frame.disposal == 3 && under != null) System.arraycopy(under, 0, pixels, 0, pixels.length)
    else if (frame.disposal == 2 || frame.disposal == 3) {
      val right = math.min(file.width, frame.left + frame.width)
      var y = frame.top
      while (y < math.min(file.height, frame.top + frame.height)) {
        if (frame.left < right) java.util.Arrays.fill(pixels, y * file.width + frame.left, y * file.width + right, 0)
        y += 1
      }
    }
}
