package everyui.render

import scala.collection.mutable

/** A GIF read as it is played: where each of its frames is in its bytes, found once, and a frame's pixels worked out as
  * they are asked for, on any thread. JavaFX plays one by itself with no way to stop it, and holds every frame of it
  * decoded for as long as it is shown. `runs` is how many times it plays, 0 for ever. */
private[render] final class GifFile private (val bytes: Array[Byte], val width: Int, val height: Int, val runs: Int,
                                             val frames: Vector[GifFrame]) {
  /** The pixels of `frame`, its box row by row, each 0xAARRGGBB, and 0 where it is clear or its bytes end early. */
  def pixels(frame: GifFrame): Array[Int] = {
    val out = new Array[Int](frame.width * frame.height)
    val colours = new Array[Int](256)
    var i = 0
    while (i < frame.colourCount) {
      val c = frame.colours + i * 3
      if (i != frame.clear)
        colours(i) = 0xff000000 | (GifFile.at(bytes, c) << 16) | (GifFile.at(bytes, c + 1) << 8) | GifFile.at(bytes, c + 2)
      i += 1
    }

    // where the next pixel goes: rows in turn, or interlaced, every eighth, those between, and so on
    var x = 0
    var y = 0
    var pass = 0
    var written = 0
    def put(index: Int): Unit = if (written < out.length) {
      out(y * frame.width + x) = colours(index & 0xff)
      written += 1
      x += 1
      if (x == frame.width) {
        x = 0
        if (!frame.interlaced) y += 1
        else {
          y += GifFile.steps(pass)
          while (y >= frame.height && pass < 3) {
            pass += 1
            y = GifFile.starts(pass)
          }
        }
      }
    }

    // LZW: codes of a growing number of bits, read from sub-blocks, each a run of pixels met before and one more
    val least = GifFile.at(bytes, frame.data)
    val clear = 1 << least
    val before = new Array[Int](4096)
    val last = new Array[Byte](4096)
    val run = new Array[Byte](4097)
    var next = clear + 2
    var bits = least + 1
    var old = -1
    var first = 0
    var held = 0
    var holding = 0
    var at = frame.data + 1
    var inBlock = 0
    var reading = least >= 1 && least <= 8
    while (reading && written < out.length) {
      while (reading && holding < bits) {
        if (inBlock == 0) {
          inBlock = GifFile.at(bytes, at)
          at += 1
        }
        if (inBlock == 0 || at >= bytes.length) reading = false
        else {
          held |= GifFile.at(bytes, at) << holding
          holding += 8
          at += 1
          inBlock -= 1
        }
      }
      if (reading) {
        val code = held & ((1 << bits) - 1)
        held >>>= bits
        holding -= bits
        if (code == clear) {
          bits = least + 1
          next = clear + 2
          old = -1
        }
        else if (code == clear + 1 || code > next || (old < 0 && code > clear)) reading = false
        else if (old < 0) {
          first = code
          old = code
          put(code)
        }
        else {
          var c = code
          var deep = 0
          // (the run being made as it is named: the last one, and its own first pixel again)
          if (code == next) {
            run(0) = first.toByte
            deep = 1
            c = old
          }
          while (c > clear) {
            run(deep) = last(c)
            deep += 1
            c = before(c)
          }
          first = c
          if (next < 4096) {
            before(next) = old
            last(next) = first.toByte
            next += 1
            if (next == (1 << bits) && bits < 12) bits += 1
          }
          old = code
          put(first)
          while (deep > 0) {
            deep -= 1
            put(run(deep) & 0xff)
          }
        }
      }
    }
    out
  }
}

private[render] object GifFile {
  // the most pixels one is played at (past it JavaFX's own reader has it), and the most a frame may have however small the
  // picture is: one past that and four times the picture is broken
  private val largest = 32L * 1024L * 1024L
  private val stray = 1024L * 1024L

  // where each pass over an interlaced frame's rows starts, and how far apart its rows are
  private val starts = Array(0, 4, 2, 1)
  private val steps = Array(8, 8, 4, 2)

  // the byte at `i`, 0 past the end
  private def at(bytes: Array[Byte], i: Int): Int = if (i >= 0 && i < bytes.length) bytes(i) & 0xff else 0
  private def two(bytes: Array[Byte], i: Int): Int = at(bytes, i) | (at(bytes, i + 1) << 8)

  /** Whether a file that starts with `head` is a GIF. */
  def is(head: Array[Byte]): Boolean =
    head.length >= 6 && head(0) == 'G' && head(1) == 'I' && head(2) == 'F' && head(3) == '8' && head(5) == 'a'

  /** `bytes` as a GIF; None for anything else, one with no frame, or one too large to play. */
  def apply(bytes: Array[Byte]): Option[GifFile] = {
    val width = two(bytes, 6)
    val height = two(bytes, 8)
    if (!is(bytes) || width == 0 || height == 0 || width.toLong * height > largest) None
    else {
      val shared = at(bytes, 10)
      val sharedCount = count(shared)
      val frames = mutable.ArrayBuffer.empty[GifFrame]
      var runs = 1
      var i = 13 + sharedCount * 3
      // what is said of the next frame before it: how long, which colour is clear, what is done with it after
      var delay = 0
      var clear = -1
      var disposal = 0
      var reading = true
      while (reading && i < bytes.length) {
        val kind = at(bytes, i)
        if (kind == 0x21) {
          val label = at(bytes, i + 1)
          if (label == 0xf9 && at(bytes, i + 2) >= 4) {
            val flags = at(bytes, i + 3)
            disposal = (flags >> 2) & 7
            delay = two(bytes, i + 4)
            clear = if ((flags & 1) != 0) at(bytes, i + 6) else -1
          }
          else if (label == 0xff && at(bytes, i + 2) == 11 && at(bytes, i + 14) == 3 && at(bytes, i + 15) == 1) {
            val said = new String(bytes, i + 3, 11, "ISO-8859-1")
            // (how many times it is played again after the first)
            if (said == "NETSCAPE2.0" || said == "ANIMEXTS1.0") {
              val again = two(bytes, i + 16)
              runs = if (again == 0) 0 else again + 1
            }
          }
          i = past(bytes, i + 2)
        }
        else if (kind == 0x2c) {
          val (w, h, flags) = (two(bytes, i + 5), two(bytes, i + 7), at(bytes, i + 9))
          val own = count(flags)
          val data = i + 10 + own * 3
          if (data >= bytes.length || w.toLong * h > math.max(stray, width.toLong * height * 4L)) reading = false
          else {
            if (w > 0 && h > 0)
              frames += GifFrame(two(bytes, i + 1), two(bytes, i + 3), w, h, (flags & 0x40) != 0,
                if (own > 0) i + 10 else 13, if (own > 0) own else sharedCount, clear, disposal,
                // (one of under 20 ms is shown for 100, as browsers do)
                if (delay < 2) 100.0 else delay * 10.0, data)
            delay = 0
            clear = -1
            disposal = 0
            i = past(bytes, data + 1)
          }
        }
        else if (kind == 0) i += 1
        else reading = false
      }
      if (frames.isEmpty) None else Some(new GifFile(bytes, width, height, runs, frames.toVector))
    }
  }

  // how many colours a table has, from the flags that say whether there is one
  private def count(flags: Int): Int = if ((flags & 0x80) != 0) 1 << ((flags & 7) + 1) else 0

  // past the run of sub-blocks at `from`, each its length and that many bytes, ended by one of none
  private def past(bytes: Array[Byte], from: Int): Int = {
    var i = from
    while (at(bytes, i) != 0) i += at(bytes, i) + 1
    i + 1
  }
}
