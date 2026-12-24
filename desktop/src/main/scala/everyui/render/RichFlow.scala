package everyui.render

import everyui.file.HeldBytes
import everyui.font.{Face, Faces}
import everyui.text.{Bidi, TextRun}
import javafx.scene.paint.Color
import javafx.scene.text.{Font, FontPosture, FontSmoothingType, FontWeight, Text, TextAlignment, TextFlow}

/** A paragraph of styled runs (`everyui.component.RichText`, `Nodes.richText`): a `Text` for each run in a `TextFlow`,
  * so a run keeps its own face, weight, slant, size, colour, strike and underline, and a link's run is followed by a
  * click. What no run names is the paragraph's own (`base`, `colour`). JavaFX draws no background behind a run, so a
  * marked span (code) is told by its face and colour alone. A run's `title` is the platform's tooltip over it. */
class RichFlow extends TextFlow with Related {
  override def queryAccessibleAttribute(attribute: javafx.scene.AccessibleAttribute, parameters: Object*): Object =
    answered(attribute, super.queryAccessibleAttribute(attribute, parameters*))

  private var runs: List[TextRun] = Nil
  private var follow: String => Unit = _ => ()
  private var family: String = ""
  private var weight: Int = 600
  private var size: Double = 32.0
  private var colour: String = "#1c1b1f"
  private var italic: Boolean = false

  /** The words of every run. */
  def text: String = runs.map(_.text).mkString

  /** Which way its words read by their first letter with a direction (`Bidi.firstStrong`), read run by run. */
  def firstStrong: Option[Boolean] = {
    var found: Option[Boolean] = None
    var rest = runs
    while (found.isEmpty && rest.nonEmpty) {
      found = Bidi.firstStrong(rest.head.text)
      rest = rest.tail
    }
    found
  }

  // whether any run's words have letters that read right to left, read run by run with nothing made
  private def rightToLeft: Boolean = runs.exists(r => Bidi.anyRightToLeft(r.text))

  /** The runs as they are laid out, each with its words as drawn (a picture is one place among them, standing for its
    * words): what the places among the flow's words (`hitTest`, `rangeShape`) count. */
  def laid: List[(TextRun, String)] = drawn.toList.map(d => (d._1, d._2))

  /** The run whose letters are under `x`, `y` in the flow's own box, where there is one: the letter JavaFX finds there
    * (`hitTest`) taken only where its box is under the point, so nothing is found between two lines or beside the
    * words, and a run wrapped over two lines is found on either. */
  def runAt(x: Double, y: Double): Option[TextRun] = if (drawn.isEmpty) None else {
    // (laid out at its own size where no layout has reached it yet: unlaid, every point is on its first letter)
    if (getWidth <= 0.0 || getHeight <= 0.0) {
      autosize()
      layout()
    }
    val hit = hitTest(new javafx.geometry.Point2D(x, y))
    val at = if (hit == null) -1 else hit.getCharIndex
    // (as the places among the words are counted: a picture is one)
    var start = 0
    var found: Option[TextRun] = None
    var k = 0
    while (found.isEmpty && k < drawn.size && at >= 0) {
      val length = if (drawn(k)._1.image.nonEmpty) 1 else drawn(k)._2.length
      if (at < start + length) {
        val under = lineBoxes(at, at + 1).exists(b =>
          x >= b._1 && x < b._1 + b._3 && y >= b._2 && y < b._2 + b._4)
        found = if (under) Some(drawn(k)._1) else None
        k = drawn.size
      }
      start += length
      k += 1
    }
    found
  }

  /** Where the words from character `from` up to `to` of its runs' words (as given, with none of the line breaks put in
    * here) are drawn in the flow's own box: a rectangle for each line, or for each stretch of one direction on a line, a
    * picture reached whole. Laid out first at the width it has been given, where the window has not got to it yet. */
  def wordBoxes(from: Int, to: Int): Vector[everyui.spatial.Rect] = if (drawn.isEmpty || to <= from) Vector.empty else {
    autosize()
    layout()
    // where each run starts, among the words given and among the places laid out
    var at = 0
    var place = 0
    var start = -1
    var end = -1
    drawn.foreach { case (run, words, _) =>
      val a = math.max(from - at, 0)
      val b = math.min(to - at, run.text.length)
      if (b > a) {
        val picture = run.image.nonEmpty
        if (start < 0) start = place + (if (picture) 0 else RichFlow.placeOf(run.text, words, a))
        end = place + (if (picture) 0 else RichFlow.placeOf(run.text, words, b - 1)) + 1
      }
      at += run.text.length
      place += (if (run.image.nonEmpty) 1 else words.length)
    }
    if (start < 0) Vector.empty else lineBoxes(start, end).toVector.map(b => everyui.spatial.Rect(b._1, b._2, b._3, b._4))
  }

  // the boxes of the places from `from` up to `to` where they are drawn, from the flow's left: JavaFX gives a range's
  // shape from its right in a flow turned right to left, though it draws the words, and finds the letter under a point,
  // from the left (26 and 28, as tried), so a passage's wash and the words selected were lit at the other side
  private def lineBoxes(from: Int, to: Int): List[(Double, Double, Double, Double)] = {
    val all = RichFlow.boxes(rangeShape(from, to))
    if (getEffectiveNodeOrientation == javafx.geometry.NodeOrientation.RIGHT_TO_LEFT)
      all.map(b => (getWidth - b._1 - b._3, b._2, b._3, b._4))
    else all
  }

  /** The words selected with the pointer lit behind their letters, from one place among the laid-out words to another
    * (`TextSelection`); none where the two are one. */
  def setLit(from: Int, to: Int): Unit = if (from != litFrom || to != litTo) {
    litFrom = from
    litTo = to
    behind()
  }
  private var litFrom = 0
  private var litTo = 0

  def setRuns(value: List[TextRun], followed: String => Unit): Unit = {
    runs = value
    follow = followed
    draw()
  }

  /** The paragraph's own face and size, for the runs that name none. */
  def setBase(family: String, weight: Int, size: Double): Unit = {
    this.family = family
    this.weight = weight
    this.size = size
    draw()
  }

  /** Every run slanted, as the paragraph's own style: a run marked italic is slanted either way. */
  def setItalic(on: Boolean): Unit = {
    italic = on
    draw()
  }

  def setSize(size: Double): Unit = {
    this.size = size
    draw()
  }

  def setColour(hex: String): Unit = {
    colour = hex
    draw()
  }

  /** Where each line sits: "left", "center" or "right". */
  def setSide(side: TextAlignment): Unit = setTextAlignment(side)

  /** How wide the runs are on one line, and how tall at `width` (or on their own lines, for -1). */
  def across(): Double = math.ceil(prefWidth(-1.0))
  def down(width: Double): Double = math.ceil(prefHeight(width))

  // words with right-to-left letters are drawn in a face that has them and broken into lines here, at the width it is
  // given, as JavaFX cannot draw them in order in a fallback face nor wrap them (`RtlText`)
  prefWidthProperty.addListener((_, _, _) => if (rightToLeft) draw())

  // the runs wrapped a hair wider than the width given: JavaFX wraps a flow at its width, and laid out once before it has
  // one (where a bounds query reaches it before the first layout pass: each letter on a line of its own), it lays the
  // runs out again from the pieces it split them into, merged back, which come to a hair more than the words measured
  // whole; at the width they measured, the last piece went onto a line of its own, cut away under a row that is a line
  // tall (a picker's row showed the first letter of its name and the tops of the rest). Measured at that width too, so
  // a line that fits as it is measured fits as it is drawn.
  override protected def setWidth(value: Double): Unit = super.setWidth(value + RichFlow.slack)

  // and where JavaFX must wrap them all the same, at a width narrower than a letter or one they were not broken for, its
  // layout throws: they are laid out on the lines they have
  override protected def computePrefHeight(width: Double): Double = {
    val at = if (width >= 0.0) width + RichFlow.slack else width
    try super.computePrefHeight(at) catch { case _: ArrayIndexOutOfBoundsException => super.computePrefHeight(-1.0) }
  }
  override protected def layoutChildren(): Unit = {
    try super.layoutChildren() catch { case _: ArrayIndexOutOfBoundsException => () }
    if (marking) shade()
  }

  private def draw(): Unit = {
    val rtl = rightToLeft
    // (after the marks behind them, where there are some)
    val lead = if (marking) 1 else 0
    // the nodes of the runs that begin as the last did kept, only those from the first that changed made again: code
    // that grows as an answer streams in draws its last lines, not the whole block; a run drawn as the one in its place
    // in every way but its words keeps its node too, its words written into it (a line whose time moves on each second)
    val alike = colour == drawnColour && italic == drawnItalic && getChildren.size == drawn.size + lead
    if (alike && !rtl && !drawnRtl && family == drawnFamily && weight == drawnWeight && size == drawnSize) {
      // left to right in the faces they had, the runs kept need nothing worked out again or made for them: a token
      // streamed into a long paragraph costs its own run
      var k = 0
      var next = runs
      while (k < drawn.size && next.nonEmpty && (next.head.text.isEmpty || next.head == drawn(k)._1)) {
        if (next.head.text.nonEmpty) k += 1
        next = next.tail
      }
      var now = drawn.take(k)
      while (k < drawn.size && next.nonEmpty &&
        (next.head.text.isEmpty || next.head == drawn(k)._1 || RichFlow.rewordable(drawn(k)._1, next.head))) {
        val run = next.head
        if (run.text.nonEmpty) {
          if (run != drawn(k)._1) getChildren.get(lead + k).asInstanceOf[Text].setText(run.text)
          now = now :+ (run, run.text, drawn(k)._3)
          k += 1
        }
        next = next.tail
      }
      val added = next.filter(_.text.nonEmpty).map(run => (run, run.text, face(run, false)))
      getChildren.remove(lead + k, getChildren.size)
      if (added.nonEmpty) getChildren.addAll(added.map(p => if (p._1.image.nonEmpty) picture(p._1, p._3)
        else piece(p._1, p._2, p._3))*)
      drawn = now ++ added
    }
    else {
      val shown = runs.filter(_.text.nonEmpty)
      val fonts = shown.map(run => face(run, rtl))
      val width = getPrefWidth
      val words = if (rtl && width > 0.0) RtlText.lines(shown.map(_.text).zip(fonts), width) else shown.map(_.text)
      val now = shown.zip(words).zip(fonts).map(p => (p._1._1, p._1._2, p._2)).toVector
      var kept = 0
      if (alike) {
        while (kept < drawn.size && kept < now.size && (drawn(kept) == now(kept) || (drawn(kept)._3 == now(kept)._3 &&
          RichFlow.rewordable(drawn(kept)._1, now(kept)._1)))) {
          if (drawn(kept) != now(kept)) getChildren.get(lead + kept).asInstanceOf[Text].setText(now(kept)._2)
          kept += 1
        }
      }
      val made = now.drop(kept).map(p => if (p._1.image.nonEmpty) picture(p._1, p._3) else piece(p._1, p._2, p._3))
      if (kept == 0) getChildren.setAll(made*)
      else {
        getChildren.remove(lead + kept, getChildren.size)
        getChildren.addAll(made*)
      }
      drawn = now
    }
    behind()
    drawnColour = colour
    drawnItalic = italic
    drawnRtl = rtl
    drawnFamily = family
    drawnWeight = weight
    drawnSize = size
  }

  // a highlighted passage's marks behind its runs while any is marked, and the words selected with the pointer lit there
  // while some are (`setLit`), drawn as the runs are laid out
  private def behind(): Unit = {
    val wanted = drawn.exists(_._1.mark.nonEmpty) || litTo > litFrom
    if (wanted && !marking) {
      if (marks == null) {
        marks = new javafx.scene.Group
        marks.setManaged(false)
        marks.setMouseTransparent(true)
      }
      getChildren.add(0, marks)
    }
    else if (!wanted && marking) getChildren.remove(0)
    if (wanted) requestLayout()
  }

  // the marks of a highlighted passage and the words selected, behind the runs: made the first time either is wanted
  private var marks: javafx.scene.Group = null
  private def marking: Boolean = marks != null && !getChildren.isEmpty && (getChildren.get(0) eq marks)

  // each marked stretch's wash, and its line along the foot of each of its lines, where the runs lie now (a picture
  // is one character of the flow's)
  private def shade(): Unit = {
    val shapes = List.newBuilder[javafx.scene.Node]
    var at = 0
    var open: Option[(Int, TextRun)] = None
    def close(end: Int): Unit = open.foreach { case (start, run) =>
      lineBoxes(start, end).foreach { case (x, y, w, h) =>
        val wash = new javafx.scene.shape.Rectangle(x, y, w, h)
        wash.setFill(Color.web(run.mark))
        shapes += wash
        if (run.markLine.nonEmpty) {
          val line = new javafx.scene.shape.Rectangle(x, y + h - 2.0, w, 2.0)
          line.setFill(Color.web(run.markLine))
          shapes += line
        }
      }
      open = None
    }
    drawn.foreach { case (run, words, _) =>
      val length = if (run.image.nonEmpty) 1 else words.length
      val same = open.exists(o => o._2.mark == run.mark && o._2.markLine == run.markLine)
      if (!same) close(at)
      if (run.mark.nonEmpty && !same) open = Some((at, run))
      at += length
    }
    close(at)
    if (litTo > litFrom) lineBoxes(litFrom, litTo).foreach { case (x, y, w, h) =>
      val lit = new javafx.scene.shape.Rectangle(x, y, w, h)
      lit.setFill(TextSelection.highlight)
      shapes += lit
    }
    marks.getChildren.setAll(shapes.result()*)
  }

  // what the nodes draw (`draw`): each run with its words and face, and the paragraph's colour and slant
  private var drawn: Vector[(TextRun, String, Font)] = Vector.empty
  private var drawnColour = ""
  private var drawnItalic = false
  private var drawnRtl = false
  private var drawnFamily = ""
  private var drawnWeight = 0
  private var drawnSize = 0.0

  // the face `run` is drawn in: its own, or the paragraph's; for right-to-left words, one that has their letters
  // unless it is the run's own (code)
  private def face(run: TextRun, rtl: Boolean): Font = {
    val named = if (run.family.nonEmpty) run.family else family
    val heavy = if (run.weight > 0) run.weight else weight
    val points = if (run.size > 0.0) run.size else size
    val font = RichFlow.font(named, heavy, run.italic || italic, points)
    if (rtl && run.family.isEmpty) RtlText.covering(font) else font
  }

  // a run's picture (`TextRun.image`): a square as tall as the letters, the picture fitted in it, set as low under the
  // line as the web sets it, so the lines are as tall before it loads as after; its words are what is read out and shown
  // on a hover
  private def picture(run: TextRun, font: Font): javafx.scene.Node = {
    val side = font.getSize * TextRun.pictureEm
    val view = new javafx.scene.image.ImageView(RichFlow.picture(run.image))
    view.setFitWidth(side)
    view.setFitHeight(side)
    view.setPreserveRatio(true)
    view.setSmooth(true)
    val box = new javafx.scene.layout.StackPane(view) {
      override def getBaselineOffset: Double = side - font.getSize * 0.3
    }
    box.setMinSize(side, side)
    box.setPrefSize(side, side)
    box.setMaxSize(side, side)
    box.setAccessibleText(run.text)
    LazyTip.set(box, if (run.title.nonEmpty) run.title else run.text)
    if (run.href.nonEmpty) {
      box.setCursor(javafx.scene.Cursor.HAND)
      box.setOnMouseClicked(e => if (e.getButton == javafx.scene.input.MouseButton.PRIMARY) {
        e.consume()
        follow(run.href)
      })
    }
    box
  }

  private def piece(run: TextRun, words: String, font: Font): Text = {
    val t = new Text(words)
    t.setFontSmoothingType(FontSmoothingType.GRAY)
    t.setFont(font)
    if (run.italic || italic) Oblique(t, true)
    t.setFill(Color.web(if (run.color.nonEmpty) run.color else colour))
    t.setStrikethrough(run.strike)
    t.setUnderline(run.underline)
    // what it says on a hover (a link's by `Link.describe`): the platform's tooltip over its letters, and to a screen
    // reader after its words
    if (run.title.nonEmpty) {
      LazyTip.set(t, run.title)
      t.setAccessibleHelp(run.title)
    }
    if (run.href.nonEmpty) {
      t.setCursor(javafx.scene.Cursor.HAND)
      t.setOnMouseClicked(e => if (e.getButton == javafx.scene.input.MouseButton.PRIMARY) {
        e.consume()
        follow(run.href)
      })
    }
    t
  }
}

object RichFlow {
  /** How much wider than its width a flow wraps (`setWidth`): far more than the rounding of a line's pieces added up,
    * far less than anything drawn moves by (a line aligned to its end, by as little). */
  val slack: Double = 0.05

  /** The boxes (left, top, width, height) a range's shape is drawn as (`TextFlow.rangeShape`): one for each line it
    * is on, each begun by a move and traced by lines. */
  def boxes(shape: Array[javafx.scene.shape.PathElement]): List[(Double, Double, Double, Double)] = {
    var out: List[(Double, Double, Double, Double)] = Nil
    var xs: List[Double] = Nil
    var ys: List[Double] = Nil
    def done(): Unit = if (xs.nonEmpty) {
      out = (xs.min, ys.min, xs.max - xs.min, ys.max - ys.min) :: out
      xs = Nil
      ys = Nil
    }
    shape.foreach {
      case m: javafx.scene.shape.MoveTo =>
        done()
        xs = List(m.getX)
        ys = List(m.getY)
      case l: javafx.scene.shape.LineTo =>
        xs = l.getX :: xs
        ys = l.getY :: ys
      case _ => ()
    }
    done()
    out.reverse.filter(b => b._3 > 0.0 && b._4 > 0.0)
  }

  /** Where character `i` of a run's `text` is among its words as they are laid out (`laid`, `RtlText.lines`: a line
    * break in place of a space, and one put in where a word longer than a line is broken). */
  def placeOf(text: String, laid: String, i: Int): Int = if (laid.length == text.length) i else {
    var k = 0
    var j = 0
    var looking = true
    while (looking && j < laid.length) {
      val put = laid.charAt(j) == '\n' && (k >= text.length || (text.charAt(k) != '\n' && text.charAt(k) != ' '))
      if (put) j += 1
      else if (k < i) {
        k += 1
        j += 1
      }
      else looking = false
    }
    j
  }

  /** Whether run `now` is drawn as `was` in every way but its words, neither a picture: in the same face, its node is
    * kept, its words written into it. */
  def rewordable(was: TextRun, now: TextRun): Boolean =
    was.image.isEmpty && now.image.isEmpty && was.copy(text = now.text) == now

  // the runs' pictures by address, loaded once, behind the drawing: a custom emoji is in many messages
  private val pictures = scala.collection.mutable.HashMap.empty[String, javafx.scene.image.Image]

  /** The runs' pictures let go, as memory is short (`Host.dropCaches`): a run drawing one keeps its own. */
  def forgetPictures(): Unit = pictures.clear()

  /** The picture at `uri` no longer kept: its source is gone (`FileAccess.release`). */
  def forgetPicture(uri: String): Unit = {
    pictures.remove(uri)
    ()
  }

  /** The picture at `uri`, loading in the background the first time it is wanted. An address that is not a URL is
    * found as an `ImageView`'s source is (`address`), as the other backends find a run's picture; one that cannot be
    * had is a picture that failed (`isError`), never an exception out of the runs being set. */
  def picture(uri: String): javafx.scene.image.Image = pictures.getOrElseUpdate(uri, {
    val at = address(uri)
    try HeldBytes(at).map(held => new javafx.scene.image.Image(new java.io.ByteArrayInputStream(held._2)))
      .getOrElse(new javafx.scene.image.Image(at, true))
    catch {
      case t: IllegalArgumentException =>
        Platform.log("image: " + everyui.log.LoggedAddress(uri) + " cannot be loaded (" +
          Option(t.getMessage).getOrElse("").replace(at, everyui.log.LoggedAddress(at)) + ")")
        new javafx.scene.image.Image(new java.io.ByteArrayInputStream(Array.emptyByteArray))
    }
  })

  /** Where a run's picture at `uri` is read from: an address with a scheme (`https:`, `file:`, `data:`) as it is,
    * anything else as an `ImageView`'s source is found (`everyui.image.Image`, `Platform.resolvePath`): a relative
    * path the app's own asset, a site-absolute one its asset where it has the file, else its server's. */
  def address(uri: String): String = if (RichFlow.scheme(uri)) uri else Platform.resolvePath(uri)

  /** Whether `uri` begins with a scheme (`https:`, `file:`, `data:`, `jar:`): an address as it is, not a path. */
  def scheme(uri: String): Boolean = everyui.image.Image.scheme(uri)

  /** A bundled face (its own italic where it has one) at `size`, or the system's where `family` is none. */
  def font(family: String, weight: Int, italic: Boolean, size: Double): Font =
    if (family.isEmpty) FontWeights("System", weight, italic, size)
    else {
      val face: Face = (if (italic) Faces.italic(family, weight) else None).getOrElse(Faces(family, weight))
      val base = Host.font(face, size)
      // a face with no italic of its own, slanted by the system where it can be
      if (italic && !face.file.toLowerCase.contains("italic"))
        Font.font(base.getFamily, if (weight >= 600) FontWeight.BOLD else FontWeight.NORMAL, FontPosture.ITALIC, size)
      else base
    }
}
