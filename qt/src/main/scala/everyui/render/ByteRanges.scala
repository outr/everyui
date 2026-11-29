package everyui.render

import everyui.network.{HttpCall, NetworkBackend}

/** Parts of a file fetched by a byte range (a BIF's index, and each of its frames: `everyui.trickplay.TrickPlay`),
  * through Spice's client (libcurl), answered on the thread that draws. */
object ByteRanges {
  /** `length` bytes of `url` from `from`, `headers` with the request: Some once a 206 brings them (or a 200 from the
    * start), None where nothing came. */
  def read(url: String, headers: Map[String, String], from: Int, length: Int, done: Option[Array[Byte]] => Unit): Unit =
    fetch(url, headers, from, length) { got =>
      done(got.collect { case (status, bytes) if status == 206 || (status == 200 && from == 0) => bytes })
    }

  /** The same range as a picture: a `data:` address of a 206 of exactly that length, or None. */
  def picture(url: String, headers: Map[String, String], from: Int, length: Int, done: Option[String] => Unit): Unit =
    fetch(url, headers, from, length) { got =>
      done(got.collect { case (206, bytes) if bytes.length == length => everyui.image.DataAddress.of("image/jpeg", bytes) })
    }

  /** Nothing is kept for a picture but its address. */
  def forget(address: String): Unit = ()

  // the status and no more than `length` bytes of the answer, the bytes as they are in the file (never compressed on
  // the way: a range of a compressed answer is not the file's); None where none came
  private def fetch(url: String, headers: Map[String, String], from: Int, length: Int)(done: Option[(Int, Array[Byte])] => Unit): Unit = {
    val asked = headers.toList ++ List("Range" -> ("bytes=" + from.toString + "-" + (from + length - 1).toString),
      "Accept-Encoding" -> "identity")
    NetworkBackend.http(HttpCall("GET", url, asked, binary = true, timeout = 20.0)).attempt.map { result =>
      val got = result.toOption.filter(r => r.status == 200 || r.status == 206)
        .map(r => (r.status, r.bytes.getOrElse(Array.emptyByteArray).take(length)))
      Platform.later(() => done(got))
    }.start()
  }
}
