package everyui.app

import everyui.component.types.WhiteSpace
import everyui.component.{Container, ImageView, RichText, ScrollContainer, TextView}
import everyui.draw.{Drawing, Figure, Path}
import everyui.image.Image
import everyui.layout.FlowLayout
import everyui.motion.{Keyframe, Track}
import everyui.render.Platform
import everyui.text.TextRun
import everyui.theme.{Palette, Theme}
import everyui.{Color, Gradient, GradientStop, Shadow, ui}
import reactify.*

/** How a box and its words can look, each in a tile of its own with its name under it, all standing still, to compare a
  * platform's with the web's picture by picture: an edge (thin, thick, round a pill, over what is cut to it), shadows
  * (soft, layered with their spreads, under a clear box, round a card that cuts what it holds, round a picture), the
  * focus ring, gradients (at angles, of several stops, fading to clear, radial, in letters, on a label), a picture
  * darkened, masks, a scroll's faded ends, what is behind a pane blurred, a container and a picture blurred, a picture
  * in an SVG (whole, covering its box, stretched), a drawing, styled runs, tab stops and a motion.
  *
  * `theme=light` for the light palette; `from=<n>` starts at the nth tile (from 0), where a phone shows a few of them;
  * `zoom=1.25` draws it all that much larger. Logs `looks <n> tiles` once built. */
object LooksDemo {
  // 32 by 18: purple down to cyan, a white disc in the middle
  private val jpeg: String = "data:image/jpeg;base64," +
    "/9j/4AAQSkZJRgABAQAAAQABAAD/2wBDAA0JCgsKCA0LCgsODg0PEyAVExISEyccHhcgLikxMC4pLSwzOko+MzZGNywtQFdBRkxO" +
    "UlNSMj5aYVpQYEpRUk//2wBDAQ4ODhMREyYVFSZPNS01T09PT09PT09PT09PT09PT09PT09PT09PT09PT09PT09PT09PT09PT09P" +
    "T09PT09PT0//wAARCAASACADASIAAhEBAxEB/8QAGQABAQADAQAAAAAAAAAAAAAAAAUBAwYE/8QAIxAAAQMDBAIDAAAAAAAAAAAA" +
    "AQACAwQFEhETIWEGMUGRsf/EABgBAAMBAQAAAAAAAAAAAAAAAAABBgIF/8QAHBEAAgIDAQEAAAAAAAAAAAAAAAIBAwQRMQUS/9oA" +
    "DAMBAAIRAxEAPwDXsqharJNc5HCNzWRs0ye78A+Vja6V7x2thpGSU87gwOdk1xHGvog/Sob7nWuZTpyqPQV3hWbRHu3j81tYJdxs" +
    "sJOOQGhB7ClbK7S/3CnlozSwPbI55GRbyABz7XNbXSzjXu1e7OjyM9a3+VbZ6kREiSCIiAP/2Q=="

  // the JPEG in an SVG of its own, 60 by 60, over a grey ground and under a red corner
  private def svg(fit: String): String = "data:image/svg+xml;utf8," + ("<svg xmlns='http://www.w3.org/2000/svg' " +
    "width='60' height='60' viewBox='0 0 60 60'><rect width='60' height='60' fill='%23888'/><image width='60' " +
    "height='60' preserveAspectRatio='" + fit + "' href='" + jpeg + "'/><path d='M0 0H16L0 16Z' fill='%23e53935'/></svg>")

  private val blue: Color = Color.fromHex("#1e88e5")
  private val red: Color = Color.fromHex("#e53935")
  private val amber: Color = Color.fromHex("#ffb300")
  private val wide: Double = 150.0
  private val high: Double = 84.0

  private def box(left: Double, top: Double, width: Double, height: Double, corner: Double = 0.0): Container = {
    val b = new Container
    b.position.left @= left
    b.position.top @= top
    b.size.width @= width
    b.size.height @= height
    b.radius @= corner
    b
  }

  private def card(corner: Double = 12.0): Container = {
    val b = box(25.0, 14.0, 100.0, 56.0, corner)
    b.backgroundColor := Theme.surface()
    b
  }

  private def words(text: String, points: Double = 14.0): TextView = new TextView {
    content @= text
    font.size @= points
    color := Theme.text()
  }

  private def picture(source: String, width: Double, height: Double): ImageView = {
    val p = new ImageView
    p.sizedByPicture @= false
    p.size.width @= width
    p.size.height @= height
    p.position.left @= (wide - width) / 2.0
    p.position.top @= (high - height) / 2.0
    Image(source).map(i => p.image @= i).startUnit()
    p
  }

  // upright bars of colour, for what is drawn over them to show or blur
  private def bars(): List[Container] = List.tabulate(10) { i =>
    val b = box(i * 15.0, 0.0, 15.0, high)
    b.backgroundColor @= (if (i % 2 == 0) blue else amber)
    b
  }

  private def tiles: List[(String, Container => Unit)] = List(
    "edge 1" -> (t => {
      val b = card()
      b.borderWidth @= 1.0
      b.borderColor := Theme.accent()
      t.children += b
    }),
    "edge 6, held cut" -> (t => {
      val b = card(20.0)
      b.borderWidth @= 6.0
      b.borderColor @= blue
      val held = box(50.0, 20.0, 80.0, 60.0)
      held.backgroundColor @= red.withAlpha(0.8)
      b.children += held
      t.children += b
    }),
    "edge, pill, clear" -> (t => {
      val b = box(25.0, 24.0, 100.0, 36.0, 999.0)
      b.borderWidth @= 2.0
      b.borderColor @= red
      t.children += b
    }),
    "rounded, not cutting" -> (t => {
      val b = card(20.0)
      b.clipsToBox @= Some(false)
      val badge = box(84.0, -8.0, 24.0, 24.0, 12.0)
      badge.backgroundColor @= red
      b.children += badge
      t.children += b
    }),
    "shadow" -> (t => {
      val b = card()
      b.shadow @= Some(Shadow(0.0, 6.0, 16.0, Color.Black.withAlpha(0.5)))
      t.children += b
    }),
    "shadows, spread" -> (t => {
      val b = card()
      b.shadows @= List(Shadow(0.0, 0.0, 0.0, amber, 3.0), Shadow(0.0, 10.0, 12.0, blue.withAlpha(0.8), -4.0))
      t.children += b
    }),
    "shadow, clear box" -> (t => {
      val b = box(25.0, 14.0, 100.0, 56.0, 12.0)
      b.backgroundColor @= blue.withAlpha(0.2)
      b.shadow @= Some(Shadow(0.0, 4.0, 14.0, red))
      t.children += b
    }),
    "shadow, held cut" -> (t => {
      val b = card(20.0)
      b.shadow @= Some(Shadow(0.0, 6.0, 16.0, Color.Black.withAlpha(0.6)))
      val held = box(50.0, 20.0, 80.0, 60.0)
      held.backgroundColor @= red
      b.children += held
      t.children += b
    }),
    "picture, shadow" -> (t => {
      val p = picture(jpeg, 96.0, 54.0)
      p.radius @= 14.0
      p.shadow @= Some(Shadow(0.0, 6.0, 16.0, Color.Black.withAlpha(0.6)))
      t.children += p
    }),
    "focus ring" -> (t => {
      val b = card()
      b.node.setFocusRing(blue.toHex, 12.0, -1.0, -1.0)
      t.children += b
    }),
    "gradient 90" -> (t => {
      val b = card()
      b.gradient @= Some(Gradient(90.0, blue, red))
      t.children += b
    }),
    "gradient 135, stops" -> (t => {
      val b = card()
      b.gradient @= Some(Gradient(135.0, List(GradientStop(blue, 0.0), GradientStop(blue, 0.3), GradientStop(amber, 0.31),
        GradientStop(red, 1.0))))
      b.borderWidth @= 2.0
      b.borderColor := Theme.text()
      t.children += b
    }),
    "gradient to clear" -> (t => {
      val b = card()
      b.backgroundColor @= Color.Clear
      b.gradient @= Some(Gradient(0.0, blue, Color.Clear))
      t.children += b
    }),
    "gradient, radial" -> (t => {
      val b = card()
      b.gradient @= Some(Gradient.radial(0.3, 0.4, 0.9, List(GradientStop(amber, 0.0), GradientStop(red, 0.5),
        GradientStop(Color.Clear, 1.0))))
      t.children += b
    }),
    "letters, gradient" -> (t => {
      val w = words("Gradient", 30.0)
      w.position.left @= 12.0
      w.position.top @= 20.0
      w.fill @= Some(Gradient(90.0, blue, red))
      t.children += w
    }),
    "label, ground" -> (t => {
      val w = words("Label", 24.0)
      w.position.left @= 25.0
      w.position.top @= 24.0
      w.radius @= 8.0
      w.gradient @= Some(Gradient(90.0, blue, amber))
      w.borderWidth @= 2.0
      w.borderColor @= red
      t.children += w
    }),
    "darkened" -> (t => {
      val p = picture(jpeg, 96.0, 54.0)
      p.node.setDarken(0.5)
      t.children += p
    }),
    "mask 90" -> (t => {
      val b = box(0.0, 0.0, wide, high)
      b.children ++= bars()
      b.mask @= Some(Gradient(90.0, Color.Clear, Color.Black))
      t.children += b
    }),
    "mask, radial" -> (t => {
      val b = box(0.0, 0.0, wide, high)
      b.children ++= bars()
      b.mask @= Some(Gradient.radial(0.5, 0.5, 0.5, List(GradientStop(Color.Black, 0.5), GradientStop(Color.Clear, 1.0))))
      t.children += b
    }),
    "scroll, faded ends" -> (t => {
      val s = new ScrollContainer
      s.size.width @= wide
      s.size.height @= high
      s.edgeFade @= 24.0
      (0 until 8).foreach { i =>
        val w = words("Line " + i.toString)
        w.position.top @= i * 20.0
        w.position.left @= 40.0
        s.content.children += w
      }
      t.children += s
      // (once it is laid out, when it has somewhere to go)
      Platform.after(0.5, () => s.offset @= 30.0)
    }),
    "behind blurred" -> (t => {
      t.children ++= bars()
      val b = box(25.0, 14.0, 100.0, 56.0, 12.0)
      b.backgroundColor @= Color.White.withAlpha(0.3)
      b.backdropBlur @= 8.0
      val w = words("Sharp")
      w.color @= Color.Black
      w.position.left @= 30.0
      w.position.top @= 18.0
      b.children += w
      t.children += b
    }),
    "container blurred" -> (t => {
      val b = card()
      b.blur @= 3.0
      val w = words("Blurred", 20.0)
      w.position.left @= 12.0
      w.position.top @= 14.0
      b.children += w
      t.children += b
    }),
    "picture blurred" -> (t => {
      val p = picture(jpeg, 96.0, 54.0)
      p.blur @= 6.0
      t.children += p
    }),
    "svg picture" -> (t => t.children += picture(svg("xMidYMid"), 72.0, 72.0)),
    "svg, slice" -> (t => t.children += picture(svg("xMidYMid slice"), 72.0, 72.0)),
    "svg, none" -> (t => t.children += picture(svg("none"), 72.0, 72.0)),
    "drawing" -> (t => {
      val d = new Drawing
      d.size.width @= wide
      d.size.height @= high
      d.figures @= List(
        Figure(Path.circle(40.0, 42.0, 26.0), fill = Some(blue.withAlpha(0.6)), stroke = Some(red), width = 3.0),
        Figure(Path.empty.moveTo(70.0, 70.0).cubicTo(90.0, 0.0, 110.0, 90.0, 140.0, 14.0), stroke = Some(amber), width = 4.0))
      t.children += d
    }),
    "styled runs" -> (t => {
      val r = new RichText
      r.font.size @= 14.0
      r.size.width @= wide
      r.whiteSpace @= WhiteSpace.Normal
      r.runs @= List(TextRun("Plain, "), TextRun("bold", weight = 700), TextRun(", "), TextRun("italic", italic = true),
        TextRun(", "), TextRun("red", color = red.toHex), TextRun(", "), TextRun("under", underline = true),
        TextRun(", "), TextRun("struck", strike = true), TextRun(", "), TextRun("larger", size = 20.0), TextRun(", "),
        TextRun("ground", background = "#ffb30080"), TextRun(", "),
        TextRun("marked", mark = "#1e88e540", markLine = blue.toHex))
      t.children += r
    }),
    "held to a width" -> (t => {
      // in a face not named, and held to its width more than once, as a list's row does as it is sized
      val w = new TextView {
        content @= "Words longer than the room they have"
        font.size @= 14.0
        color := Theme.text()
      }
      t.children += w
      w.maxWidth @= 130.0
      w.maxWidth @= 110.0
      val one = new TextView {
        content @= "Words"
        font.size @= 14.0
        visible @= false
      }
      t.children += one
      Platform.after(0.5, () => {
        w.maxWidth @= 120.0
        w.measure.trigger()
      })
      Platform.after(1.0, () => {
        val kept = w.size.width() <= 120.5 && w.size.height() > one.size.height() * 1.5
        Platform.log(if (kept) "looks held ok"
          else "[error] looks: words held to 120 are " + w.size.width() + " by " + w.size.height())
      })
    }),
    "tab stops, 4" -> (t => {
      val w = words("a\tb\tc\n\td\te")
      w.whiteSpace @= WhiteSpace.Pre
      w.tabSize @= 4
      w.position.top @= 20.0
      t.children += w
    }),
    "motion, held" -> (t => {
      val b = box(45.0, 27.0, 60.0, 30.0, 6.0)
      b.backgroundColor @= blue
      // (each a cycle that stays where it is, so a picture of it is always the same)
      b.motion @= List(Track(Track.Rotation, 1.0, List(Keyframe(0.0, 0.5), Keyframe(1.0, 0.5))),
        Track(Track.Position, 1.0, List(Keyframe(0.0, 20.0, -6.0), Keyframe(1.0, 20.0, -6.0))),
        Track(Track.Opacity, 1.0, List(Keyframe(0.0, 0.7), Keyframe(1.0, 0.7))))
      t.children += b
    }))

  def run(): Unit = {
    if (Platform.launchArg("theme") == "light") Theme.palette @= Palette.light
    Platform.launchArg("zoom").toDoubleOption.foreach(z => everyui.theme.UiScale.factor @= z)
    ui.backgroundColor := Theme.background()
    val page = new ScrollContainer
    page.size.width := ui.size.width()
    page.size.height := ui.size.height()
    val sheet = new Container
    sheet.size.width := ui.size.width()
    sheet.padding @= 16.0
    sheet.layout @= Some(FlowLayout(20.0, 16.0))
    val shown = tiles.drop(Platform.launchArg("from").toIntOption.getOrElse(0))
    shown.foreach { case (name, fill) =>
      val tile = new Container
      tile.size.width @= wide
      tile.size.height @= high + 22.0
      val stage = box(0.0, 0.0, wide, high)
      fill(stage)
      val label = words(name, 11.0)
      label.position.top @= high + 4.0
      tile.children ++= List(stage, label)
      sheet.children += tile
    }
    page.content.children += sheet
    ui.children += page
    Platform.log("looks " + shown.size.toString + " tiles")
    // a frozen frame (--freeze) once the pictures have come
    if (Platform.freezeSeconds() >= 0.0) Platform.after(2.0, () => Platform.frozen())
  }
}
