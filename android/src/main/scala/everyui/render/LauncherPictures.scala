package everyui.render

import android.content.Context
import android.graphics.{Bitmap, BitmapFactory, BitmapShader, Canvas, Matrix, Paint, Shader}
import everyui.image.DataAddress
import everyui.widget.WidgetPicture
import java.net.{HttpURLConnection, URL}

/** The pictures the launcher shows for the app (`WidgetPicture`), as bitmaps: a widget's, a shortcut's. One by address is
  * kept on the device as it is fetched (`PictureStore`), so it is drawn offline and after a restart; it is fetched only
  * off the main thread. Every picture is decoded no larger than it is drawn, as a widget's bitmaps between them may take
  * no more than a screen and a half's memory. The few drawn last are kept, so a redraw does not decode them again. */
private[everyui] object LauncherPictures {
  /** The largest a bitmap is made. */
  val mostSide: Int = 1024
  /** The most bytes a fetched picture may be. */
  val mostBytes: Int = 4 * 1024 * 1024
  private val timeout = 3000

  private val drawn = new java.util.LinkedHashMap[String, Bitmap](16, 0.75f, true) {
    override def removeEldestEntry(eldest: java.util.Map.Entry[String, Bitmap]): Boolean = this.size > 24
  }
  @volatile private var kept: PictureStore = null

  /** `picture` as a bitmap `side` pixels square (`mostSide` at most), filled and cut from its middle, to a circle where it
    * is a `Round`; None where it cannot be had. An icon is white, on nothing. */
  def bitmap(context: Context, picture: WidgetPicture, side: Int): rapid.Task[Option[Bitmap]] =
    rapid.Task(square(context, picture, side))

  /** `bitmap`, on this thread. */
  private[render] def square(context: Context, picture: WidgetPicture, side: Int): Option[Bitmap] = {
    val pixels = math.max(1, math.min(mostSide, side))
    val round = picture match {
      case _: WidgetPicture.Round => true
      case _ => false
    }
    WidgetPicture.core(picture) match {
      case icon: WidgetPicture.Icon => WidgetViews.bitmap(context, icon, pixels).map(b => cut(b, pixels, round))
      case disc: WidgetPicture.Disc => WidgetViews.bitmap(context, disc, pixels)
      case letter: WidgetPicture.Letter => NoticeIcon.lettered(letter, pixels, round)
      case other => made(context, other, pixels.toString + (if (round) " round" else " square"),
        b => decode(b, pixels, covers = true).map(d => cut(d, pixels, round)))
    }
  }

  /** `picture`, one by address or given whole, no larger than `pixels` either way, its shape kept. */
  private[render] def fitted(context: Context, picture: WidgetPicture, pixels: Int): Option[Bitmap] =
    made(context, picture, pixels.toString,
      b => decode(b, pixels, covers = false).map(d => WidgetViews.within(d, pixels)))

  /** The pictures at `urls` no longer kept on the device. */
  private[render] def drop(context: Context, urls: Set[String]): Unit = if (urls.nonEmpty) store(context).drop(urls)

  /** The bitmaps kept in memory let go, as it is short (`WidgetViews.forget`). */
  private[render] def forget(): Unit = drawn.synchronized(drawn.clear())

  private def store(context: Context): PictureStore = synchronized {
    if (kept == null) kept = new PictureStore(new java.io.File(context.getNoBackupFilesDir, "everyui-pictures"), fetch,
      () => System.currentTimeMillis())
    kept
  }

  // `picture` as `make` has it of its bytes, or as it was made last where they are the same and it was made `how` it is
  private def made(context: Context, picture: WidgetPicture, how: String,
                   make: Array[Byte] => Option[Bitmap]): Option[Bitmap] =
    try source(context, picture).flatMap { (name, bytes) =>
      val key = name + " " + how
      Option(drawn.synchronized(drawn.get(key))).orElse {
        val bitmap = make(bytes)
        bitmap.foreach(b => drawn.synchronized(drawn.put(key, b)))
        bitmap
      }
    }
    // (an OutOfMemoryError too: a widget without its picture rather than none)
    catch {
      case t: Throwable =>
        Platform.logError("launcher: no picture for " + picture.toString.take(200), t)
        None
    }

  // the picture's encoded bytes, and a name for them that others do not have
  private def source(context: Context, picture: WidgetPicture): Option[(String, Array[Byte])] = picture match {
    case WidgetPicture.Url(url) if url.startsWith("data:") => DataAddress(url).map((_, b) => (PictureStore.name(url), b))
    case WidgetPicture.Url(url) =>
      store(context).picture(url, mayFetch = NoticePicture.offMain).map(k => (k.name + "-" + k.fetched.toString, k.bytes))
    case data: WidgetPicture.Data => WidgetPicture.bytes(data).map(b => (PictureStore.name(data.base64), b))
    case WidgetPicture.Asset(path) =>
      val in = context.getAssets.open(path)
      try PictureStore.read(in, Int.MaxValue).map(b => ("asset " + path, b)) finally in.close()
    case _ => None
  }

  // the bytes at `url` where they are a picture's: a page saying the network wants a sign-in is not kept in its place
  private def fetch(url: String): Option[Array[Byte]] = try unpinned(url).openConnection() match {
    case connection: HttpURLConnection =>
      connection.setConnectTimeout(timeout)
      connection.setReadTimeout(timeout)
      try {
        val code = connection.getResponseCode
        val bytes =
          if (code != 200 || connection.getContentLength > mostBytes) None
          else {
            val in = connection.getInputStream
            try PictureStore.read(in, mostBytes) finally in.close()
          }
        val picture = bytes.filter(b => bounds(b).nonEmpty)
        if (picture.isEmpty) Platform.log("launcher: no picture at " + url + " (HTTP " + code.toString + ")")
        picture
      }
      finally connection.disconnect()
    case _ => None
  }
  catch {
    case e: Exception =>
      Platform.log("launcher: picture not fetched (" + e.getClass.getSimpleName + "): " + url)
      None
  }

  // (one on a pinned origin cannot be held to its key here: Network.origins)
  private def unpinned(url: String): URL = {
    everyui.network.PinnedFetch.refuse(url)
    new URL(url)
  }

  private def bounds(bytes: Array[Byte]): Option[(Int, Int)] = {
    val options = new BitmapFactory.Options
    options.inJustDecodeBounds = true
    BitmapFactory.decodeByteArray(bytes, 0, bytes.length, options)
    if (options.outWidth <= 0 || options.outHeight <= 0) None else Some((options.outWidth, options.outHeight))
  }

  // decoded at the largest sampling whose shorter side (its longer where it is not to cover) is still `pixels`
  private def decode(bytes: Array[Byte], pixels: Int, covers: Boolean): Option[Bitmap] = bounds(bytes).flatMap { (w, h) =>
    val side = if (covers) math.min(w, h) else math.max(w, h)
    var sample = 1
    while (side / (sample * 2) >= pixels) sample *= 2
    val options = new BitmapFactory.Options
    options.inSampleSize = sample
    Option(BitmapFactory.decodeByteArray(bytes, 0, bytes.length, options))
  }

  // `b` filling a square of `pixels`, or the circle in it, cut from its middle
  private def cut(b: Bitmap, pixels: Int, round: Boolean): Bitmap =
    if (!round && b.getWidth == pixels && b.getHeight == pixels) b
    else {
      val scale = math.max(pixels.toFloat / b.getWidth, pixels.toFloat / b.getHeight)
      val place = new Matrix
      place.setScale(scale, scale)
      place.postTranslate((pixels - b.getWidth * scale) / 2f, (pixels - b.getHeight * scale) / 2f)
      val out = Bitmap.createBitmap(pixels, pixels, Bitmap.Config.ARGB_8888)
      val canvas = new Canvas(out)
      val paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG)
      if (round) {
        val shader = new BitmapShader(b, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
        shader.setLocalMatrix(place)
        paint.setShader(shader)
        canvas.drawCircle(pixels / 2f, pixels / 2f, pixels / 2f, paint)
      }
      else canvas.drawBitmap(b, place, paint)
      out
    }
}
