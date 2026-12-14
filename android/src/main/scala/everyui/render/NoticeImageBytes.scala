package everyui.render

import everyui.push.NoticeImage
import java.io.{ByteArrayOutputStream, InputStream}
import java.util.concurrent.{Callable, ExecutorService, Future, TimeUnit}

/** The plain rules of a picture inside a notification (`NoticeImage`), apart from Android's classes so that they are
  * checked on the JVM (NoticeImageSpec): how many bytes are read and where reading stops, what type the bytes are, how
  * far a picture is sampled down as it is decoded, and how long the notice waits for it. `NoticeImages` fetches and
  * decodes with them. */
private[render] object NoticeImageBytes {
  /** What came back for a picture: its status, the length it said (-1 for none), its Content-Type ("" for none), and
    * its body, opened only where the status and length let it be read. */
  trait Response {
    def status: Int
    def length: Long
    def contentType: String
    def body(): InputStream
  }

  /** A picture's bytes and their type, or why there are none: a status other than 200, a length past
    * `NoticeImage.most` (said, or found as it is read), or a type other than the four (`typeOf`). */
  def fetched(response: Response, named: Option[String]): Either[String, (Array[Byte], String)] =
    if (response.status != 200) Left("status " + response.status.toString)
    else if (response.length > NoticeImage.most) Left("too large (" + response.length.toString + " bytes said)")
    else {
      val in = response.body()
      val bytes = try read(in, NoticeImage.most) finally in.close()
      bytes match {
        case None => Left("too large (past " + NoticeImage.most.toString + " bytes)")
        case Some(b) => typeOf(named, Some(response.contentType), b) match {
          case Some(t) => Right((b, t))
          case None => Left("not a JPEG, PNG, WebP or GIF")
        }
      }
    }

  /** `in`'s bytes, None where there are more than `most`: it stops reading one chunk past it, so a large body is never
    * held whole. */
  def read(in: InputStream, most: Int): Option[Array[Byte]] = {
    val out = new ByteArrayOutputStream
    val chunk = new Array[Byte](16384)
    var n = in.read(chunk)
    while (n >= 0 && out.size <= most) {
      out.write(chunk, 0, n)
      if (out.size <= most) n = in.read(chunk)
    }
    if (out.size > most) None else Some(out.toByteArray)
  }

  /** The type of a picture: the one its push names ("noticeImageType"), else its Content-Type, where either is one of
    * the four, else what its first bytes say (`sniffed`); None where none is. */
  def typeOf(named: Option[String], contentType: Option[String], bytes: Array[Byte]): Option[String] =
    named.flatMap(NoticeImage.typeNamed).orElse(contentType.flatMap(NoticeImage.typeNamed)).orElse(sniffed(bytes))

  /** The type the first bytes of a file say it is: JPEG (FF D8 FF), PNG (89 'PNG' 0D 0A 1A 0A), GIF ("GIF87a" or
    * "GIF89a") or WebP ("RIFF", four bytes, "WEBP"); None for anything else. */
  def sniffed(bytes: Array[Byte]): Option[String] = {
    def at(i: Int): Int = if (i < bytes.length) bytes(i) & 0xff else -1
    def text(from: Int, s: String): Boolean = s.indices.forall(i => at(from + i) == s.charAt(i).toInt)
    if (at(0) == 0xff && at(1) == 0xd8 && at(2) == 0xff) Some("image/jpeg")
    else if (at(0) == 0x89 && text(1, "PNG") && at(4) == 0x0d && at(5) == 0x0a && at(6) == 0x1a && at(7) == 0x0a)
      Some("image/png")
    else if (text(0, "GIF87a") || text(0, "GIF89a")) Some("image/gif")
    else if (text(0, "RIFF") && text(8, "WEBP")) Some("image/webp")
    else None
  }

  /** The sampling a picture of `width` by `height` is decoded at to fit a box of `boxWidth` by `boxHeight`: the largest
    * power of two that still leaves it at least the size it is shown at, so a large photo never costs its full size in
    * memory and is never decoded smaller than it is drawn. */
  def sample(width: Int, height: Int, boxWidth: Int, boxHeight: Int): Int = {
    val over = math.max(width.toDouble / math.max(1, boxWidth), height.toDouble / math.max(1, boxHeight))
    var s = 1
    while (s * 2 <= over) s *= 2
    s
  }

  /** The size a picture of `width` by `height` is shown at in a box of `boxWidth` by `boxHeight`: as large as it fits,
    * never larger than it is. */
  def fitted(width: Int, height: Int, boxWidth: Int, boxHeight: Int): (Int, Int) = {
    val scale = math.min(1.0, math.min(boxWidth.toDouble / math.max(1, width), boxHeight.toDouble / math.max(1, height)))
    (math.max(1, math.round(width * scale).toInt), math.max(1, math.round(height * scale).toInt))
  }

  /** `task`'s answer where it gives one within `budget` milliseconds, run on `pool`; None where it is late (it is
    * stopped), fails or gives none, `said` told why. The notice is posted without the picture, never late. */
  def within[A](pool: ExecutorService, budget: Long, task: () => Option[A], said: String => Unit): Option[A] =
    awaited(started(pool, task), budget, said)

  /** `task` started on `pool`, to be `awaited`. */
  def started[A](pool: ExecutorService, task: () => Option[A]): Future[Option[A]] =
    pool.submit(new Callable[Option[A]] {
      override def call(): Option[A] = task()
    })

  /** `running`'s answer where it gives one within `budget` milliseconds; None where it is late (it is stopped),
    * fails or gives none, `said` told why. */
  def awaited[A](running: Future[Option[A]], budget: Long, said: String => Unit): Option[A] = {
    try running.get(math.max(0L, budget), TimeUnit.MILLISECONDS)
    catch {
      case t: Throwable =>
        running.cancel(true)
        val why = Option(t.getCause).getOrElse(t)
        said(why.getClass.getSimpleName + Option(why.getMessage).map(": " + _).getOrElse(""))
        None
    }
  }
}
