package everyui.qt

import everyui.Color
import everyui.theme.Palette
import org.scalatest.matchers.should.Matchers
import org.scalatest.wordspec.AnyWordSpec

import java.io.File

/** A control taken out of the window and put back is drawn whole again, what it holds with it, where Voidcraft's desktop
  * (0.1.104, 2026-12) now and then showed a Composer's Stop as its circle alone, with no glyph, while a reply came. The
  * example's `--demo=putback` (PutBackDemo) on an X display of the spec's own: two composers and a plain round box with
  * a glyph in it, taken out and put back each way an app does it, by the demo's keys: Stop with every reply; busy
  * before the window first shows; busy as the page the composer is on is out of the window, or hidden in it; the
  * palette changed while Stop is out; the page gone and back between two replies; and with no Composer, the box alone,
  * the box while what holds it is out for that turn (as a Composer's row of Stop and Send is), and its glyph's colour
  * changed so. After each key the walk waits, by the progress the app makes, until the screen shows what it should
  * (`shows`), and saves the screen, where this reads the same points again. Of a control there, the glyph's middle, its
  * ground beside the glyph and (Stop's) its outline are read, so a circle with no glyph, a glyph with no circle and
  * nothing at all each read wrong; of one taken out, what is behind it. Under each renderer. */
class QtPutBackSpec extends AnyWordSpec with Matchers {
  QtLayerSpec.started

  private val root = SpecTarget("everyui-qt-put-back-spec").getAbsoluteFile

  // a point of the window, the colour it should be, and what it is of
  private case class Look(what: String, at: (Int, Int), colour: Color)
  // a key of the demo's pressed (none for the window as it first shows), the word it logs, and what the screen then shows
  private case class Step(name: String, key: String, word: String, looks: List[Look])

  private val first = PutBackDemo.firstStop
  private val early = PutBackDemo.earlyStop
  private val round = PutBackDemo.round

  // Stop there: its glyph's square reaches 5 px from its middle, its circle 18, its outline the last 1.5 of them
  private def stop(at: (Int, Int), p: Palette): List[Look] = List(Look("Stop's glyph", at, p.text),
    Look("Stop's ground beside its glyph", (at._1, at._2 - 10), p.raised), Look("Stop's outline", (at._1 - 18, at._2), p.muted))
  // Stop not there: the composer's card
  private def noStop(p: Palette): List[Look] = List(Look("the card where Stop's glyph was", first, p.raised),
    Look("the card where Stop's outline was", (first._1 - 18, first._2), p.raised))
  // the round box there: its glyph's square reaches 8 px from its middle, its circle 30
  private def disc(glyph: Color = PutBackDemo.yellow): List[Look] = List(Look("the round box's glyph", round, glyph),
    Look("the round box beside its glyph", (round._1, round._2 - 15), PutBackDemo.blue))
  private val noDisc: List[Look] = List(Look("the window where the round box's glyph was", round, PutBackDemo.grey),
    Look("the window where the round box was", (round._1, round._2 - 15), PutBackDemo.grey))
  // the page not in sight: the window's ground at each
  private val noPage: List[Look] = List(first, early, round).map(p => Look("the window with no page", p, PutBackDemo.grey))

  private val dark = Palette.dark
  private val light = Palette.light

  private def busy(name: String, looks: List[Look]): Step = Step(name, "F6", "busy", looks)
  private def page(name: String, looks: List[Look]): Step = Step(name, "F7", "page", looks)
  private def sight(name: String, looks: List[Look]): Step = Step(name, "F9", "sight", looks)
  private def palette(name: String, looks: List[Look]): Step = Step(name, "F10", "palette", looks)
  private def alone(name: String, looks: List[Look]): Step = Step(name, "F5", "round", looks)
  private def held(name: String, looks: List[Look]): Step = Step(name, "F8", "holder", looks)

  private val atFirst = List(Step("first", "", "", stop(early, dark) ++ noStop(dark) ++ disc()))
  private val replies = (1 to 3).toList.flatMap(i => List(busy("reply-" + i, stop(first, dark)),
    busy("replied-" + i, noStop(dark))))
  // the page gone and back with no reply coming, then a reply: Stop is not touched while the page is away
  private val pageGone = List(page("between-away", noPage), page("between-back", stop(early, dark) ++ noStop(dark) ++ disc()),
    busy("between-reply", stop(first, dark)), busy("between-replied", noStop(dark)))
  private val away = List(page("away", noPage), busy("away-reply", noPage), page("away-back", stop(first, dark) ++ stop(early, dark)),
    busy("away-replied", noStop(dark)))
  private val hidden = List(sight("hidden", noPage), busy("hidden-reply", noPage),
    sight("hidden-shown", stop(first, dark) ++ stop(early, dark)), busy("hidden-replied", noStop(dark)))
  private val palettes = List(palette("light", stop(early, light) ++ noStop(light)), busy("light-reply", stop(first, light)),
    busy("light-replied", noStop(light)), palette("dark", stop(early, dark) ++ noStop(dark)),
    busy("dark-reply", stop(first, dark)))
  private val plain = (1 to 3).toList.flatMap(i => List(alone("round-out-" + i, noDisc), alone("round-in-" + i, disc())))
  private val inHolder = (1 to 2).toList.flatMap(i => List(held("holder-out-" + i, noDisc), held("holder-in-" + i, disc()))) ++
    List(held("holder-out-3", noDisc), page("holder-away", noPage), page("holder-back", noDisc), held("holder-in-3", disc()))
  private val coloured = List(Step("colour", "F4", "colour", disc(PutBackDemo.white)),
    Step("colour-again", "F4", "colour", disc()))

  private val steps = atFirst ++ replies ++ pageGone ++ away ++ hidden ++ palettes ++ plain ++ inHolder ++ coloured

  // how far a channel may be from what is wanted
  private val by = 16

  private def solid(c: Color): Int = (c.redInt << 16) | (c.greenInt << 8) | c.blueInt
  private def hex(c: Int): String = "%06x".format(c & 0xffffff)
  private def close(c: Int, want: Color): Boolean =
    List(16, 8, 0).forall(s => math.abs(((c >> s) & 0xff) - ((solid(want) >> s) & 0xff)) <= by)

  "The colours checked" should {
    "tell a glyph and an outline from their ground, and a control from what is behind it" in {
      for (p <- List(dark, light)) {
        close(solid(p.text), p.raised) shouldBe false
        close(solid(p.muted), p.raised) shouldBe false
        close(solid(p.text), PutBackDemo.grey) shouldBe false
      }
      for (a <- List(PutBackDemo.yellow, PutBackDemo.white, PutBackDemo.grey)) close(solid(a), PutBackDemo.blue) shouldBe false
      close(solid(PutBackDemo.yellow), PutBackDemo.white) shouldBe false
      close(solid(dark.raised), PutBackDemo.grey) shouldBe false
    }
  }

  for (renderer <- QtOnDisplay.renderers) {
    s"A control taken out of the window and put back under the $renderer renderer" should {
      lazy val dir = new File(root, renderer)
      def png(step: Step): File = new File(dir, step.name + ".png")
      lazy val ran = {
        steps.foreach(s => png(s).delete())
        // (the first look has the window's start to wait for)
        val walk = List("renderer") ++ steps.zipWithIndex.flatMap { case (s, i) =>
          (if (s.key.isEmpty) Nil else List("key:" + s.key, "until:putback " + i + " " + s.word + ":10")) ++
            s.looks.map(l => "shows:" + l.at._1 + ":" + l.at._2 + ":" + hex(solid(l.colour)) + ":" + by + ":" +
              (if (i == 0) 30 else 5)) ++ List("screen:" + png(s))
        } ++ List("quit")
        QtOnDisplay.run(SpecApps.example, Seq("--demo=putback", "--size=900x640", "--assets=" + QtOnDisplay.assets),
          walk.mkString(";"), "1", dir, seconds = 420, renderer = renderer)
      }
      def clue: String = ran.lines.filter(l => l.contains("ran out") || l.contains("failed")).take(20).mkString("\n") + "\n" +
        ran.lines.takeRight(20).mkString("\n")
      def check(all: List[Step]): Unit = all.foreach { s =>
        val f = png(s)
        withClue(f.toString + " was not saved: " + clue) {
          ran.lines should not be empty
          f.isFile shouldBe true
        }
        val (px, w, _) = QtOnDisplay.decode(f)
        val k = w / 900.0
        s.looks.foreach { l =>
          val c = px(math.floor(l.at._2 * k).toInt * w + math.floor(l.at._1 * k).toInt)
          withClue(l.what + " in " + f.getName + " is #" + hex(c) + ", not #" + hex(solid(l.colour)) + ": ") {
            close(c, l.colour) shouldBe true
          }
        }
      }

      "run to its end, drawn by that renderer" in {
        withClue(clue) {
          ran.code shouldBe 0
          ran.lines.filter(_.contains("ran out")) shouldBe Nil
          val drew = if (renderer == "quick") "Quick (" else "(raster)"
          ran.lines.exists(l => l.contains("[walk] renderer ") && l.contains(drew)) shouldBe true
        }
      }
      "show Stop's glyph where a composer was busy before the window first showed" in check(atFirst)
      "show Stop's glyph with each reply, and no Stop after it" in check(replies)
      "show Stop's glyph with a reply after the composer's page went and came back" in check(pageGone)
      "show Stop's glyph where the reply began while the composer's page was out of the window" in check(away)
      "show Stop's glyph where the reply began while the composer's page was hidden" in check(hidden)
      "show Stop's glyph in the palette's colours, changed while Stop was out" in check(palettes)
      "show a round box's glyph each time it is put back" in check(plain)
      "show a round box's glyph put back while what holds it was out, and no box once it is taken out so" in check(inHolder)
      "show a glyph's colour changed while what holds it was out" in check(coloured)
    }
  }
}
