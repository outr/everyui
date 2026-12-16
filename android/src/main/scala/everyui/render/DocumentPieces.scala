package everyui.render

import java.io.{IOException, InputStream}
import java.nio.ByteBuffer
import java.nio.channels.FileChannel

/** A document read a piece at a time (`PickedFile.read`), from where its provider lets it be read. `channel` opens it
  * for a positioned read where its descriptor is a file (None where it is a pipe, a provider making the bytes as they
  * are read); there each piece is read where it lies, the channel opened and closed for it. Where it is not, the
  * document is read forward through `stream`, kept open between pieces: the next piece in order is read on from where
  * the last ended, one further on skips what is between, and one behind it opens the document again and skips to it.
  * Once the stream ends it is closed. One piece is read at a time. */
final class DocumentPieces(channel: () => Option[FileChannel], stream: () => InputStream) {
  // whether the document has been found to be no file (a pipe), so every piece is read forward
  private var piped = false
  // the stream read forward, and how far into the document it is
  private var forward: Option[InputStream] = None
  private var at = 0L

  /** The `length` bytes from `offset` on, fewer where the document ends first, none past its end. */
  def read(offset: Long, length: Int): Array[Byte] = synchronized {
    if (length <= 0 || offset < 0L) new Array[Byte](0)
    else {
      val positioned = if (piped) None else try channel() catch { case _: IOException => None }
      positioned match {
        case Some(c) =>
          try readAt(c, offset, length)
          catch {
            // a descriptor that said it was a file and would not seek after all
            case _: IOException =>
              piped = true
              streamed(offset, length)
          }
          finally c.close()
        case None =>
          piped = true
          streamed(offset, length)
      }
    }
  }

  /** The stream let go, where one is open. */
  def close(): Unit = synchronized {
    forward.foreach(s => try s.close() catch { case _: IOException => () })
    forward = None
    at = 0L
  }

  private def readAt(c: FileChannel, offset: Long, length: Int): Array[Byte] = {
    val out = new Array[Byte](length)
    val buffer = ByteBuffer.wrap(out)
    var more = true
    while (more && buffer.hasRemaining) {
      if (c.read(buffer, offset + buffer.position().toLong) < 0) more = false
    }
    if (buffer.position() == length) out else java.util.Arrays.copyOf(out, buffer.position())
  }

  private def streamed(offset: Long, length: Int): Array[Byte] = {
    if (forward.isEmpty || offset < at) {
      close()
      forward = Some(stream())
    }
    val in = forward.get
    if (skipped(in, offset - at)) {
      val out = new Array[Byte](length)
      var got = 0
      var n = in.read(out, 0, length)
      while (n >= 0 && got < length) {
        got += n
        n = if (got < length) in.read(out, got, length - got) else 0
      }
      at = offset + got.toLong
      if (n < 0) close()
      if (got == length) out else java.util.Arrays.copyOf(out, got)
    }
    else {
      close()
      new Array[Byte](0)
    }
  }

  // `count` bytes of `in` passed over: false where it ends first
  private def skipped(in: InputStream, count: Long): Boolean = {
    var left = count
    var ended = false
    val scratch = new Array[Byte](8192)
    while (left > 0L && !ended) {
      val n = in.skip(left)
      if (n > 0L) left -= n
      else {
        // skip may pass over nothing without the stream having ended: a read says which
        val r = in.read(scratch, 0, math.min(left, scratch.length.toLong).toInt)
        if (r < 0) ended = true else left -= r.toLong
      }
    }
    at += count - left
    !ended
  }
}
