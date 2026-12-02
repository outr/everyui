package everyui.checks

import java.io.File
import scala.sys.process.*

/** A PdfView on Android, over the system's PdfRenderer, on an emulator of the caller's (never a device: its serial must
  * be an `emulator-` one): the example's APK (`android/out-apk/everyui.apk`) launched with `demo=pdf` (the sample PDF,
  * `everyui.app.SamplePdf`) and each case's words, what it logs read from logcat and the screen from `screencap`. As
  * the desktop's PdfViewSpec and QtPdfSpec check, by the colours on the screen (the emulator's screen is the phone's,
  * so by how much of each square shows rather than where): the page count; the first page's red square fitted to the
  * width; a zoom of a half, the first two pages' squares both showing and smaller; the third page gone to, the first's
  * square gone; a damaged file said to be one, no page drawn; and no selection, PdfRenderer reading no words. Exits 1
  * where a check fails.
  *
  *   PdfAndroidCheck <emulator serial> [apk]
  */
object PdfAndroidCheck {
  private val colours = List(0xe61a1a, 0x1ab333, 0x1a33e6)
  private val activity = "com.outr.everyui/everyui.activity.MainActivity"

  private def close(c: Int, rgb: Int, by: Int): Boolean =
    List(16, 8, 0).forall(s => math.abs(((c >> s) & 0xff) - ((rgb >> s) & 0xff)) <= by)

  def main(args: Array[String]): Unit = {
    val serial = args.headOption.getOrElse(sys.error("usage: PdfAndroidCheck <emulator serial> [apk]"))
    if (!serial.startsWith("emulator-")) sys.error("PdfAndroidCheck runs on an emulator alone, not " + serial)
    val apk = args.lift(1).getOrElse("android/out-apk/everyui.apk")
    def adb(words: String*): String = (Seq("adb", "-s", serial) ++ words).!!
    adb("install", "-r", apk)
    var failed = List.empty[String]
    def check(what: String, ok: Boolean): Unit = {
      println((if (ok) "[pdf-android] ok " else "[pdf-android] FAILED ") + what)
      if (!ok) failed :+= what
    }
    // the demo launched with `extras`, its log until `until` shows (or `seconds` pass), then the screen
    def launch(extras: Seq[(String, String)], until: String, seconds: Int = 40): (List[String], Array[Int]) = {
      adb("logcat", "-c")
      adb((Seq("shell", "am", "start", "-S", "-W", "-n", activity, "--es", "demo", "pdf") ++
        extras.flatMap { case (k, v) => Seq("--es", k, v) })*)
      val end = System.currentTimeMillis() + seconds * 1000L
      var lines = List.empty[String]
      while (System.currentTimeMillis() < end && !lines.exists(_.contains(until))) {
        Thread.sleep(500)
        lines = adb("logcat", "-d", "-s", "everyui:I").linesIterator.toList
      }
      Thread.sleep(3000)   // the pages in sight drawn, after the document opens
      lines = adb("logcat", "-d", "-s", "everyui:I", "AndroidRuntime:E").linesIterator.toList
      val png = File.createTempFile("everyui-pdf-android-", ".png")
      (Seq("adb", "-s", serial, "exec-out", "screencap", "-p") #> png).!
      val image = javax.imageio.ImageIO.read(png)
      png.delete()
      val px = image.getRGB(0, 0, image.getWidth, image.getHeight, null, 0, image.getWidth)
      (lines, px)
    }
    def count(px: Array[Int], rgb: Int): Int = px.count(c => close(c, rgb, 40))
    def crashed(lines: List[String]): Boolean = lines.exists(l => l.contains("FATAL") || l.contains("uncaught"))

    val (fitted, fittedPx) = launch(Nil, "pdf pages")
    check("the page count is 3", fitted.exists(_.contains("pdf pages 3")) && !crashed(fitted))
    // (on a tall screen the first page is still the one at the top, the next ones showing under it)
    check("the first page said to be at the top", !fitted.exists(l => l.contains("pdf page 1") || l.contains("pdf page 2")))
    val fittedRed = count(fittedPx, colours.head)
    check("the first page's square, fitted to the width: " + fittedRed + " pixels", fittedRed > fittedPx.length / 10)

    val (zoomed, zoomedPx) = launch(Seq("zoom" -> "0.5"), "pdf zoom 0.5")
    check("a zoom of a half, the first page still the one at the top",
      !zoomed.exists(l => l.contains("pdf page 1") || l.contains("pdf page 2")))
    val (zr, zg) = (count(zoomedPx, colours.head), count(zoomedPx, colours(1)))
    check("a zoom of a half: both squares, smaller (" + zr + ", " + zg + ")",
      !crashed(zoomed) && zr > 1000 && zg > 1000 && zr < fittedRed / 4 && math.abs(zr - zg) < zr / 5)

    val (paged, pagedPx) = launch(Seq("page" -> "2"), "pdf page 2")
    check("the third page gone to", !crashed(paged) && paged.exists(_.contains("pdf page 2")) &&
      count(pagedPx, colours(2)) > pagedPx.length / 10 && count(pagedPx, colours.head) == 0)

    val (damaged, damagedPx) = launch(Seq("file" -> "damaged"), "pdf problem")
    check("a damaged file said to be one, no page drawn", !crashed(damaged) &&
      damaged.exists(_.contains("pdf problem This PDF is damaged and can't be shown.")) &&
      colours.map(c => count(damagedPx, c)).sum == 0)

    val (selected, _) = launch(Seq("zoom" -> "0.5", "select" -> "1"), "pdf pages")
    check("no selection: PdfRenderer reads no words", !crashed(selected) && !selected.exists(_.contains("pdf selection")))

    adb("shell", "am", "force-stop", "com.outr.everyui")
    println(if (failed.isEmpty) "[pdf-android] all passed" else "[pdf-android] failed: " + failed.size)
    if (failed.nonEmpty) sys.exit(1)
  }
}
