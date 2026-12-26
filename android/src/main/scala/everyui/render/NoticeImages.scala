package everyui.render

import android.content.Context
import android.graphics.{Bitmap, BitmapFactory}
import everyui.push.NoticeImage
import java.io.InputStream
import java.net.{HttpURLConnection, URL}

/** A picture inside a push's notification (`PushMessage.picture`: "noticeImage"), fetched as the faces are
  * (`NoticePicture`): a plain GET with no sign-in (the server hands a signed link that lasts a few minutes), over http
  * or https, within the faces' time (`NoticePicture.budget`, counted from when the push began to be posted), no more
  * than `NoticeImage.most` bytes, of a type the push names, else its Content-Type, else its first bytes say, among JPEG,
  * PNG, WebP and GIF (a GIF's first frame) (`NoticeImageBytes`). It is decoded sampled down to the size it is shown at
  * (`box`) so a large photo never costs its full size in memory, and written as a file for the shade
  * (`NoticeFiles`). Late, too large, not a picture or not there, the notice is posted without it. The few fetched last
  * are kept, so a notice posted again (a reply's) has its picture without another fetch. */
private[render] object NoticeImages {
  private val kept = new java.util.LinkedHashMap[String, FetchedImage](4, 0.75f, true) {
    override def removeEldestEntry(eldest: java.util.Map.Entry[String, FetchedImage]): Boolean = this.size > 4
  }

  /** The pictures kept let go (`PushAccess.signedOut`). */
  def forget(): Unit = kept.synchronized(kept.clear())

  /** The largest a picture is shown: the screen's width, a big picture's 256 dp high, neither past 1080 pixels. */
  def box(context: Context): (Int, Int) = {
    val metrics = context.getResources.getDisplayMetrics
    (math.min(1080, math.min(metrics.widthPixels, metrics.heightPixels)), math.min(1080, math.round(256 * metrics.density)))
  }

  /** `image` begun to be fetched, decoded and kept, off the main thread, while the rest of the notice is made: what
    * waits for it until `deadline` (milliseconds since 1970), None where it did not come by then or is not one to show. */
  def begin(context: Context, image: NoticeImage, deadline: Long): () => Option[FetchedImage] = {
    val at = image.url.trim
    Option(kept.synchronized(kept.get(at))).filter(f => f.file.forall(n => NoticeFiles.exists(context, n))) match {
      case Some(f) => () => Some(f)
      case None =>
        val (width, height) = box(context)
        val running = NoticeImageBytes.started(NoticePicture.pool, () => fetch(context, at, image.namedType, width, height))
        () => {
          val got = NoticeImageBytes.awaited(running, deadline - System.currentTimeMillis(),
            why => Platform.log("notice: picture not shown (" + why + "): " + at))
          got.foreach(f => kept.synchronized(kept.put(at, f)))
          got
        }
    }
  }

  private def fetch(context: Context, url: String, named: Option[String], width: Int, height: Int): Option[FetchedImage] = {
    // (one on a pinned origin cannot be held to its key here: Network.origins)
    everyui.network.PinnedFetch.refuse(url)
    val connection = new URL(url).openConnection().asInstanceOf[HttpURLConnection]
    connection.setConnectTimeout(NoticePicture.budget.toInt)
    connection.setReadTimeout(NoticePicture.budget.toInt)
    connection.setUseCaches(false)
    try {
      val response = new NoticeImageBytes.Response {
        def status: Int = connection.getResponseCode
        def length: Long = connection.getContentLength.toLong
        def contentType: String = Option(connection.getContentType).getOrElse("")
        def body(): InputStream = connection.getInputStream
      }
      NoticeImageBytes.fetched(response, named) match {
        case Left(why) =>
          Platform.log("notice: picture not shown (" + why + "): " + url)
          None
        case Right((bytes, mimeType)) => decode(bytes, width, height).map { b =>
          // written as a JPEG where it came as one, else as a PNG (a GIF's first frame, a WebP's, a PNG's transparency)
          val written = if (mimeType == "image/jpeg") "image/jpeg" else "image/png"
          FetchedImage(b, NoticeFiles.write(context, b, written), written)
        }
      }
    }
    finally connection.disconnect()
  }

  /** `bytes` decoded at the sampling that fits `width` by `height` (`NoticeImageBytes.sample`), then scaled to fit it. */
  private def decode(bytes: Array[Byte], width: Int, height: Int): Option[Bitmap] = {
    val bounds = new BitmapFactory.Options
    bounds.inJustDecodeBounds = true
    BitmapFactory.decodeByteArray(bytes, 0, bytes.length, bounds)
    if (bounds.outWidth <= 0 || bounds.outHeight <= 0) None
    else {
      val options = new BitmapFactory.Options
      options.inSampleSize = NoticeImageBytes.sample(bounds.outWidth, bounds.outHeight, width, height)
      Option(BitmapFactory.decodeByteArray(bytes, 0, bytes.length, options)).map { b =>
        val (w, h) = NoticeImageBytes.fitted(b.getWidth, b.getHeight, width, height)
        if (w == b.getWidth && h == b.getHeight) b else Bitmap.createScaledBitmap(b, w, h, true)
      }
    }
  }

  /** `picture` cut to the large icon's square from its middle: what a collapsed notification shows beside its words. */
  def thumbnail(context: Context, picture: Bitmap): Bitmap = {
    val r = context.getResources
    val side = math.max(r.getDimensionPixelSize(android.R.dimen.notification_large_icon_width),
      r.getDimensionPixelSize(android.R.dimen.notification_large_icon_height))
    val scale = math.max(side.toDouble / picture.getWidth, side.toDouble / picture.getHeight)
    val scaled = Bitmap.createScaledBitmap(picture, math.max(side, math.round(picture.getWidth * scale).toInt),
      math.max(side, math.round(picture.getHeight * scale).toInt), true)
    Bitmap.createBitmap(scaled, (scaled.getWidth - side) / 2, (scaled.getHeight - side) / 2, side, side)
  }
}
