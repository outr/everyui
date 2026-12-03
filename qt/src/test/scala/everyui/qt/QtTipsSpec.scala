package everyui.qt

import org.scalatest.matchers.should.Matchers
import org.scalatest.wordspec.AnyWordSpec

import java.io.File

/** A component with a rich tip (`tipView`) shows that tip alone as the pointer rests on it, its plain `tooltip` only what
  * a screen reader hears, as the web has it: the example's `--demo=tips` (TipsDemo: a rail of icon buttons with a
  * tooltip and a RichTip each, packed so a tip under one lies over the next, its last with a plain tooltip alone; a tile
  * with a rich tip holding a part with a plain tooltip; a card with a plain tooltip alone) as a program on an X display
  * of the spec's own (QtOnDisplay), under each renderer, its walk handing the pointer to the window as the system does
  * and logging the tips showing (`tip`: Qt's own plain tip's words, and whose tip EveryUI draws), with an AT-SPI bus of
  * the spec's own beside it (AtSpiBus). Voidcraft saw Qt's plain tip drawn over the rich tip's header, and once the last
  * rail item's rich tip left up as the pointer rested on the next. Each renderer: a rail item shows its rich tip and no
  * plain one; the pointer moved along the rail shows the current item's alone, the last one gone at once; moved to
  * empty space, none; the plain card still shows Qt's own tip; a plain rail item's tip goes as the pointer moves on to a
  * rich one, and a part's plain tip inside a component with a rich tip never shows; the window losing the system's
  * focus closes a rich tip; and a reader hears each rail item's tooltip as its description. */
class QtTipsSpec extends AnyWordSpec with Matchers with OnQtThread {
  QtLayerSpec.started

  private def mid(name: String): String = {
    val (l, t, w, h) = TipsDemo.at(name)
    (l + w / 2).toString + ":" + (t + h / 2).toString
  }

  /** What the run logged, and each rail item's description as a reader reads it. */
  private case class Seen(ran: QtOnDisplay.Ran, described: Map[String, String]) {
    /** The `tip` lines logged after the walk's `log:<step>`, before the next `log:`: (native, rich) each. */
    def tips(step: String): List[(String, String)] = ran.after("[walk] log:" + step).drop(1)
      .takeWhile(l => !l.contains("[walk] log:")).filter(_.contains("[walk] tip native=")).map { l =>
        val s = l.substring(l.indexOf("tip native=") + "tip native=".length)
        val at = s.lastIndexOf(" rich=")
        (s.substring(0, at), s.substring(at + " rich=".length).trim)
      }
    /** The rich tips made and not yet taken apart by the walk's `log:<step>`. */
    def live(step: String): List[String] = {
      val upTo = ran.before("[walk] log:" + step)
      val made = upTo.filter(_.contains("tips made ")).map(l => l.substring(l.indexOf("tips made ") + 10).trim)
      val gone = upTo.filter(_.contains("tips gone ")).map(l => l.substring(l.indexOf("tips gone ") + 10).trim)
      made.diff(gone)
    }
    def clue: String = ran.lines.filter(l => l.contains("[walk]") || l.contains("tips ")).mkString("\n") +
      "\ndescribed " + described
  }

  private def walk(treeRead: File): String = List(
    "until:tips up:60", "activate", "wait:0.5", "log:tree", "await:" + treeRead.getPath + ":120",
    "log:both", "hover:" + mid("rail1"), "wait:1.8", "tip",
    "log:rail2", "hover:" + mid("rail2"), "wait:0.2", "tip", "wait:1.6", "tip",
    "log:rail3", "hover:" + mid("rail3"), "wait:0.2", "tip", "wait:1.6", "tip",
    "log:back1", "hover:" + mid("rail2"), "hover:" + mid("rail1"), "wait:1.8", "tip",
    "log:empty", "hover:700:560", "wait:0.2", "tip", "wait:1.6", "tip",
    "log:plain", "hover:" + mid("plain"), "wait:1.8", "tip",
    "log:neighbour", "hover:" + mid("rail4"), "wait:1.8", "tip", "hover:" + mid("rail3"), "wait:0.2", "tip", "wait:1.6",
    "tip",
    "log:child", "hover:700:560", "wait:0.5", "hover:" + mid("child"), "wait:2.0", "tip", "wait:1.0", "tip",
    "log:blur", "hover:" + mid("rail1"), "wait:1.8", "tip", "away", "wait:0.5", "tip", "back", "wait:0.5",
    "log:end", "quit").mkString(";")

  private def see(renderer: String): Seen = {
    val dir = new File("target/everyui-qt-tips-spec/" + renderer).getAbsoluteFile
    dir.mkdirs()
    val treeRead = new File(dir, "tree-read")
    treeRead.delete()
    var bus: Option[AtSpiBus] = None
    var reader: Option[AtSpi] = None
    var described = Map.empty[String, String]
    try {
      val ran = QtOnDisplay.run(SpecApps.example, Seq("--demo=tips", "--size=900x640"), walk(treeRead), "1", dir,
        seconds = 180, renderer = renderer,
        env = { display =>
          val b = new AtSpiBus(display, new File(dir, "bus"))
          bus = Some(b)
          val r = new AtSpi(b.path)
          reader = Some(r)
          val until = System.nanoTime() + 20000000000L
          while (!r.registryUp && b.registryAlive && System.nanoTime() < until) Thread.sleep(50L)
          b.env
        },
        alongside = { log =>
          val until = System.nanoTime() + 120000000000L
          def has: Boolean = log.isFile &&
            new String(java.nio.file.Files.readAllBytes(log.toPath), "UTF-8").contains("[walk] log:tree")
          while (!has && System.nanoTime() < until) Thread.sleep(100L)
          reader.foreach { r =>
            val windows = r.apps.map(r.children).find(_.exists(w => r.role(w) == "frame")).getOrElse(Nil)
            val all = windows.flatMap(w => r.walk(w)).map(_._1)
            described = all.filter(n => r.role(n) == "push button" && r.name(n).startsWith("Rail "))
              .map(n => r.name(n) -> r.description(n)).toMap
          }
          treeRead.createNewFile()
        })
      Seen(ran, described)
    } finally {
      reader.foreach(_.close())
      bus.foreach(_.stop())
    }
  }

  for (renderer <- QtOnDisplay.renderers) {
    s"Tips under the $renderer renderer" should {
      lazy val seen = see(renderer)

      "show a component's rich tip alone, never Qt's plain tip with it" in withClue(seen.clue) {
        seen.ran.code shouldBe 0
        seen.tips("both") shouldBe List(("", "Rail 1, 1 unread"))
        seen.live("rail2") shouldBe List("Rail 1")
      }
      "show only the current rail item's tip as the pointer moves along the rail" in withClue(seen.clue) {
        // (the last one gone as the pointer comes onto the next, the next's after its delay)
        seen.tips("rail2") shouldBe List(("", ""), ("", "Rail 2, 2 unread"))
        seen.live("rail3") shouldBe List("Rail 2")
        seen.tips("rail3") shouldBe List(("", ""), ("", "Rail 3, 3 unread"))
        seen.live("back1") shouldBe List("Rail 3")
        seen.tips("back1") shouldBe List(("", "Rail 1, 1 unread"))
        seen.live("empty") shouldBe List("Rail 1")
      }
      "close it as the pointer moves to empty space" in withClue(seen.clue) {
        seen.tips("empty") shouldBe List(("", ""), ("", ""))
        seen.live("plain") shouldBe Nil
      }
      "still show Qt's own tip for a plain tooltip alone" in withClue(seen.clue) {
        seen.tips("plain") shouldBe List(("Plain card", ""))
      }
      "hold back a neighbour's plain tip, and a part's inside a component with a rich tip" in withClue(seen.clue) {
        seen.tips("neighbour") shouldBe List(("Settings", ""), ("", ""), ("", "Rail 3, 3 unread"))
        // (Qt's own tip would come 0.1 s after the rich one, over it)
        seen.tips("child") shouldBe List(("", "Tile, working"), ("", "Tile, working"))
      }
      "close a rich tip as the window loses the system's focus" in withClue(seen.clue) {
        seen.tips("blur") shouldBe List(("", "Rail 1, 1 unread"), ("", ""))
        seen.live("end") shouldBe Nil
      }
      "keep each rail item's tooltip as what a screen reader hears of it" in withClue(seen.clue) {
        seen.described shouldBe (1 to 3).map(i => ("Rail " + i) -> ("Rail " + i + ", " + i + " unread")).toMap
      }
    }
  }
}
