package everyui.webcheck

import java.nio.file.{Files, Paths}
import java.util.concurrent.TimeUnit

/** A `Ring` as a headless Chrome draws it: the example's `demo=rings` grid (11, 16, 24 and 48 px, lit 0.05, 0.25, 0.5
  * and 0.9, as a pie and thin), shot at 1, 1.25, 1.5, 1.75, 2 and 3 device pixels to the CSS pixel, and with the app
  * drawn 1.1 and 1.25 times larger, each pie sampled as `RingDrawnSpec` samples JavaFX's and QtRingSpec Qt's: at the
  * middle of its lit part and of its track, and below its middle, either side of the line its halves meet on, where a
  * pie lit less than half of the way is all track (no sliver of the half still turning into view) and one lit more is
  * all lit (no seam of the track between its halves). The browser snaps a box's cut to whole pixels and draws what turns
  * where it falls; an 11 px pie at 1.5 showed a seam down its middle, and at 1 a sliver below its centre. Then the same
  * of `hung=1`, Voidcraft's rail tiles as they are, an 11 px pie on a disc hung past the corner of a tile that lets what
  * it holds hang out of it, at each of those ratios and sizes. Shot by the browser's own `--screenshot` (muted, its
  * profile its own and removed after), as the protocol's calls can hang on a loaded machine. Exits 1 where a check fails.
  *
  *   RingCheck <page dir> [--chrome <binary>]
  */
object RingCheck {
  private val usage = "usage: RingCheck <page dir> [--chrome <binary>]"
  private val diameters = List(11.0, 16.0, 24.0, 48.0)
  private val fractions = List(0.05, 0.25, 0.5, 0.9)
  /** Each pie of the grid: its diameter, its fraction, and its centre, as RingsDemo lays the grid out. */
  private val grid = for ((d, row) <- diameters.zipWithIndex; (f, column) <- fractions.zipWithIndex)
    yield (d, f, 120.0 + column * 64.0 + 32.0, 40.0 + row * 64.0 + 32.0)
  /** Each of `hung=1`'s pies, as RingsDemo.hungAt places them (40 + 64 a fraction along, 65 down, 11 px). */
  private val hung = for ((f, i) <- fractions.zipWithIndex) yield (11.0, f, 40.0 + i * 64.0 + 5.5, 40.0 + 25.0 + 5.5)

  def main(args: Array[String]): Unit = {
    val chrome = args.dropWhile(_ != "--chrome").drop(1).headOption.getOrElse(DevTools.defaultChrome)
    val page = Paths.get(args.headOption.getOrElse(sys.error(usage))).toAbsolutePath.resolve("index.html").toUri.toString
    val wrong = for {
      (variant, pies) <- List(("", grid), ("&hung=1", hung))
      (ratio, zoom) <- List(1.0, 1.25, 1.5, 1.75, 2.0, 3.0).map(r => (r, 1.0)) ++ List((1.0, 1.1), (1.5, 1.1), (1.0, 1.25), (1.5, 1.25))
      problem <- {
        val found = check(chrome, page, variant, pies, ratio, zoom)
        println("[rings] " + (if (found.isEmpty) "ok" else "FAILED") + (if (variant.isEmpty) "" else " hung") + " at " + ratio +
          " device pixels to the pixel, drawn " + zoom + " times" + found.map("\n  " + _).mkString)
        found
      }
    } yield problem
    println(if (wrong.isEmpty) "[rings] all passed" else "[rings] failed: " + wrong.size)
    if (wrong.nonEmpty) sys.exit(1)
  }

  // the demo (with `variant`'s arguments) shot at `ratio`, the app drawn `zoom` times larger: what of `pies` is drawn wrong
  private def check(chrome: String, page: String, variant: String, pies: List[(Double, Double, Double, Double)], ratio: Double,
                    zoom: Double): List[String] = {
    val profile = Files.createTempDirectory("everyui-rings")
    val shot = profile.resolve("rings.png")
    try {
      val query = "?demo=rings" + variant + (if (zoom != 1.0) "&zoom=" + zoom else "")
      val p = new ProcessBuilder(chrome, "--headless=new", "--disable-gpu", "--no-sandbox", "--mute-audio", "--disable-extensions",
        "--hide-scrollbars", "--user-data-dir=" + profile, "--force-device-scale-factor=" + ratio, "--window-size=900,400",
        "--virtual-time-budget=6000", "--screenshot=" + shot, page + query)
        .redirectErrorStream(true).redirectOutput(ProcessBuilder.Redirect.DISCARD).start()
      if (!p.waitFor(90, TimeUnit.SECONDS)) {
        p.descendants().forEach(d => { d.destroyForcibly(); () })
        p.destroyForcibly()
      }
      if (!Files.exists(shot)) List("no picture was taken")
      else sampled(javax.imageio.ImageIO.read(shot.toFile), pies, ratio, zoom)
    } finally Files.walk(profile).sorted(java.util.Comparator.reverseOrder()).forEach(f => Files.deleteIfExists(f))
  }

  private def sampled(picture: java.awt.image.BufferedImage, pies: List[(Double, Double, Double, Double)], ratio: Double,
                      zoom: Double): List[String] = {
    def pixel(x: Double, y: Double): (Int, Int) = {
      val c = picture.getRGB(math.floor(x * zoom * ratio).toInt, math.floor(y * zoom * ratio).toInt)
      ((c >> 16) & 0xff, c & 0xff)
    }
    def red(p: (Int, Int)): Boolean = p._1 > p._2 + 40
    def blue(p: (Int, Int)): Boolean = p._2 > p._1 + 40
    def allRed(p: (Int, Int)): Boolean = p._1 >= 200 && p._2 <= 80
    for {
      (d, f, cx, cy) <- pies
      problem <- {
        // the radius along the middle of its stroke
        val radius = d * 0.375
        val what = "pie " + d.toInt + " px at " + f
        def at(turn: Double): (Int, Int) =
          pixel(cx + radius * math.sin(turn * 2.0 * math.Pi), cy - radius * math.cos(turn * 2.0 * math.Pi))
        val below = for (down <- List(0.1, 0.2, 0.3, 0.4); across <- List(-1.0, -0.5, 0.0, 0.5, 1.0))
          yield (cx + across / (zoom * ratio) * (if (f > 0.5) 0.5 else 1.0), cy + d * down)
        List(
          Option.when(!red(at(f / 2.0)))(what + ": its lit part is not lit " + at(f / 2.0)),
          Option.when(!blue(at(f + (1.0 - f) / 2.0)))(what + ": its track is not shown " + at(f + (1.0 - f) / 2.0)),
          if (f >= 0.5) None else below.find(p => red(pixel(p._1, p._2))).map(p => what + ": lit below its middle at " + p),
          if (f <= 0.5) None else below.find(p => !allRed(pixel(p._1, p._2))).map(p => what + ": a seam between its halves at " + p)
        ).flatten
      }
    } yield problem
  }
}
