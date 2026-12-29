package everyui.push

import everyui.render.Platform
import everyui.widget.{WidgetColour, WidgetMotion, WidgetNode, WidgetPicture, WidgetStep, WidgetText}

/** A notice's view (`NoticeView`) made ready for the room Android gives one: what it cannot show left out (`drawn`),
  * and what does not fit at the person's text size (`collapsed`, `expanded`). What a view says may have come in a push,
  * so its words, pictures and parts are held to a size a notification can carry. Heights are in dp: the drawn view's
  * own, where the platform measures it (`real`, Android's `NoticeViews`), else an estimate (`height`). */
object NoticeFit {
  /** The room a closed notification has. */
  val collapsedHeight: Double = 48.0
  /** The least an opened one has: Android promises no more. A device known to give more says so (`NoticeViews`). */
  val expandedHeight: Double = 252.0
  /** What of an opened one's room is left free, as a phone may draw a little higher than it was measured. */
  val spare: Double = 8.0
  /** The least a pressed row of an opened one is high: a finger's. */
  val pressedHeight: Double = 48.0
  /** The width a view has on a phone 360 dp wide, within Android's margins. */
  val width: Double = 240.0

  /** The most characters of one part's words. */
  val mostWords: Int = 1024
  /** The most parts of one version of the view, and the most pictures among them. */
  val mostParts: Int = 100
  val mostPictures: Int = 12
  /** The largest a picture is drawn. */
  val mostPicture: Double = 48.0
  /** How many of a list's rows are shown. */
  val firstRows: Int = 8
  /** How many views deep a part may go: Android throws past ten, the root among them. A row or a column is one, one
    * more on a ground, one more where it is pressed, and one more for a row with `leading` parts; what moves takes
    * more (`moved`), and so does a least height on what is first put in a row or a column for it (`raised`). */
  val mostDepth: Int = 9

  /** `node` as a notification can show it: a list its first rows, pictures by address left out, words, pictures and
    * parts held to their most, and a part too deep its words alone. None where nothing is left. */
  def drawn(node: WidgetNode): Option[WidgetNode] = {
    var parts = mostParts
    var pictures = mostPictures
    def all(nodes: Vector[WidgetNode], room: Int): Vector[WidgetNode] = nodes.flatMap(n => at(n, room).toList)
    def boxed(node: WidgetNode, cost: Int, room: Int, make: Int => WidgetNode): Option[WidgetNode] =
      if (room > cost) Some(make(room - cost))
      else {
        val words = said(node)
        if (words.isEmpty || room < 1) None else Some(WidgetNode.Text(cut(words)))
      }
    def at(node: WidgetNode, room: Int): Option[WidgetNode] =
      if (parts <= 0 || room < 1) None
      else {
        parts -= 1
        node match {
          case WidgetNode.Text(words, style, colour, lines, label) =>
            // a line is one line, whatever breaks were in the message it shows
            val line = if (lines == 1) words.take(mostWords * 2).split("[\\r\\n]+").map(_.trim).filter(_.nonEmpty)
              .mkString(" ") else words
            Some(WidgetNode.Text(cut(line), style, colour, lines, cut(label)))
          case WidgetNode.Picture(source, size, label) =>
            val bundled = WidgetPicture.core(source) match {
              case _: WidgetPicture.Icon | _: WidgetPicture.Disc | _: WidgetPicture.Letter => true
              case _ => false
            }
            if (!bundled) Platform.log("notice: a picture that is no bundled icon left out of its view")
            if (!bundled || pictures <= 0) None
            else {
              pictures -= 1
              val held = if (size.isNaN) 24.0 else math.max(1.0, math.min(mostPicture, size))
              Some(WidgetNode.Picture(source, held, cut(label)))
            }
          case WidgetNode.Row(every, gap, tap, ground, align) =>
            val inner = WidgetNode.beside(every)
            val led = if (leading(inner) > 0) 1 else 0
            boxed(node, cost(tap.nonEmpty, ground.nonEmpty) + led, room,
              r => WidgetNode.Row(all(inner, r), gap, tap, ground, align))
          case WidgetNode.Column(inner, gap, tap, ground) =>
            boxed(node, cost(tap.nonEmpty, ground.nonEmpty), room,
              r => {
                val shown = all(inner, r)
                WidgetNode.Column(if (shown.size < inner.size) undivided(shown) else shown, gap, tap, ground)
              })
          case WidgetNode.Button(label, icon, tap) =>
            val shown = if (pictures > 0) icon else None
            if (shown.nonEmpty) pictures -= 1
            Some(WidgetNode.Button(cut(label), shown, tap))
          case WidgetNode.Items(rows, empty) =>
            val shown = if (rows.nonEmpty) rows.take(firstRows)
              else Vector(WidgetNode.Text(empty, WidgetText.Body, WidgetColour.Muted, 2))
            boxed(node, 1, room, r => WidgetNode.Column(all(shown, r), 8.0))
          case WidgetNode.Spacer => Some(WidgetNode.Spacer)
          case WidgetNode.Divider => Some(WidgetNode.Divider)
          case WidgetNode.Heightened(least, inner) => at(inner, room).map(i => raising(WidgetNode.height(least), i, room))
          case WidgetNode.Scaled(by, inner) => at(inner, room).map(i => WidgetNode.Scaled(by, i))
          // no shadow on Android's own ground
          case WidgetNode.Shadowed(inner) => at(inner, room)
          // the size outside, then the height, the outer of two motions, and a list's rows as the column they are drawn as
          case WidgetNode.Animated(motion, WidgetNode.Heightened(least, inner)) =>
            at(WidgetNode.Heightened(least, WidgetNode.Animated(motion, inner)), room)
          case WidgetNode.Animated(motion, WidgetNode.Scaled(by, inner)) =>
            at(WidgetNode.Scaled(by, WidgetNode.Animated(motion, inner)), room)
          case WidgetNode.Animated(motion, WidgetNode.Animated(_, inner)) => at(WidgetNode.Animated(motion, inner), room)
          case WidgetNode.Animated(motion, inner) =>
            at(inner, room).map { node =>
              val ready = motion match {
                case WidgetMotion.Close(place, ghost) =>
                  WidgetMotion.Close(place, at(WidgetNode.still(ghost), room - 1).getOrElse(WidgetNode.Spacer))
                case other => other
              }
              moving(ready, node, room)
            }
        }
      }
    at(node, mostDepth)
  }

  /** `view` with nothing moving and no effect: what is shown where the person has turned animations off. */
  def still(view: NoticeView): NoticeView = NoticeView(WidgetNode.still(view.collapsed), WidgetNode.still(view.expanded),
    view.smaller.map(WidgetNode.still))

  // `node`, ready to be drawn in `room`, at least `least` high: left out, rather than any of what it holds, where its
  // views would go deeper than Android draws
  private def raising(least: Double, node: WidgetNode, room: Int): WidgetNode = node match {
    case WidgetNode.Scaled(by, inner) => WidgetNode.Scaled(by, raising(least, inner, room))
    case WidgetNode.Heightened(other, inner) => WidgetNode.Heightened(math.max(least, other), inner)
    case _ if least <= 0.0 || depth(node) + raised(node) > room => node
    case _ => WidgetNode.Heightened(least, node)
  }

  // how many views deeper `node` goes with a least height
  private def raised(node: WidgetNode): Int = if (WidgetNode.heightens(node)) 0 else 1

  // `parts` with no divider left over nothing, one part kept
  private def undivided(parts: Vector[WidgetNode]): Vector[WidgetNode] =
    parts.take(math.max(1, parts.lastIndexWhere(p => WidgetNode.core(p) != WidgetNode.Divider) + 1))

  // `node`, ready to be drawn in `room`, moving, where it can: a motion that has nothing to move, or whose views would
  // go deeper than Android draws, is left out rather than any of what it moves
  private def moving(motion: WidgetMotion, node: WidgetNode, room: Int): WidgetNode = {
    val nothing = (node, motion) match {
      case (WidgetNode.Spacer, _) => true
      case (_: WidgetNode.Column, _) => false
      case (_, _: WidgetMotion.Close) => true
      case _ => false
    }
    // the whole view (but on a card) moves in the two that `mostDepth` leaves of Android's: its parts stand straight in the
    // root, one less deep than they are counted
    val grounded = node match {
      case WidgetNode.Column(_, _, _, ground) => ground.nonEmpty
      case _ => false
    }
    val more = if (room == mostDepth && !grounded) 0 else moved(motion, node)
    if (nothing || within(motion, node) + more > room) node else WidgetNode.Animated(motion, node)
  }

  // how many views deep `node` goes
  private def depth(node: WidgetNode): Int = node match {
    case WidgetNode.Row(parts, _, tap, ground, _) =>
      cost(tap.nonEmpty, ground.nonEmpty) + (if (leading(parts) > 0) 1 else 0) + deepest(parts)
    case WidgetNode.Column(parts, _, tap, ground) => cost(tap.nonEmpty, ground.nonEmpty) + deepest(parts)
    case WidgetNode.Items(rows, _) => 1 + deepest(rows)
    case WidgetNode.Scaled(_, inner) => depth(inner)
    case WidgetNode.Animated(motion, inner) => within(motion, inner) + moved(motion, inner)
    case WidgetNode.Heightened(_, inner) => depth(inner) + raised(inner)
    case _ => 1
  }

  private def deepest(parts: Vector[WidgetNode]): Int = parts.map(depth).maxOption.getOrElse(0)

  private def within(motion: WidgetMotion, node: WidgetNode): Int = motion match {
    case WidgetMotion.Close(_, ghost) => math.max(depth(node), 1 + depth(ghost))
    case _ => depth(node)
  }

  /** How many views deeper `node` goes at the most as it moves: a frame it moves in, and in a row one that keeps its
    * width; for a column whose parts move, one for those, one where each closes up, and one that holds a part with the
    * gap above it. */
  private def moved(motion: WidgetMotion, node: WidgetNode): Int = node match {
    case WidgetNode.Column(_, gap, _, _) if WidgetMotion.parted(motion) =>
      val closing = motion match {
        case _: WidgetMotion.Close => 1
        case _ => 0
      }
      1 + closing + (if (WidgetStep.gap(gap) > 0.0) 1 else 0)
    case _ => 2
  }

  /** How many of a row's first parts are kept together at its start, their words cut short before what follows them is
    * pushed out: those before its one `Spacer`, where words are among them and more is beside them (a heading and its
    * count, a name and a time at the far end). 0 for a row laid out as its parts are. */
  def leading(parts: Vector[WidgetNode]): Int = {
    val at = parts.map(WidgetNode.bare).indexOf(WidgetNode.Spacer)
    val others = parts.filter(p => WidgetNode.bare(p) != WidgetNode.Spacer)
    val words = parts.take(math.max(0, at)).map(WidgetNode.core).exists { case _: WidgetNode.Text => true; case _ => false }
    if (words && others.size == parts.size - 1 && others.size > 1 && !WidgetNode.stretches(others)) at else 0
  }

  /** The closed view: `view.collapsed`, its last parts left out where they do not fit. `points` is how many dp high
    * words of a size are at the person's text size, `wide` the view's width, and `real` a part's height as it is
    * drawn, None where it cannot be told. */
  def collapsed(view: NoticeView, points: Double => Double, wide: Double = width,
                real: WidgetNode => Option[Double] = _ => None): Option[WidgetNode] =
    drawn(view.collapsed).map(n => trimmed(n, collapsedHeight,
      p => real(p).getOrElse(height(p, points, wide, 0.0))))

  /** The opened view, in a room `most` high: the first of `view.expanded` and `view.smaller` that fits with `spare`
    * left, else the last of them with its last parts left out. */
  def expanded(view: NoticeView, points: Double => Double, wide: Double = width, most: Double = expandedHeight,
               real: WidgetNode => Option[Double] = _ => None): Option[WidgetNode] = {
    val versions = (view.expanded +: view.smaller).flatMap(n => drawn(n).toList)
    val tall = (p: WidgetNode) => real(p).getOrElse(height(p, points, wide, pressedHeight))
    versions.find(n => tall(n) <= most - spare)
      .orElse(versions.lastOption.map(n => trimmed(n, most - spare, tall)))
  }

  /** Whether an effect meant for the rows of `view.expanded` (`NoticeView.effectOnRows`) falls on them, `shown` being what
    * is drawn: that version, whole, each part with a least height no higher than it. `outgrown` is whether one came out
    * higher as it was measured, None where it could not be, for the estimate. */
  def onRows(view: NoticeView, shown: WidgetNode, outgrown: Option[Boolean], points: Double => Double,
             wide: Double = width): Boolean = {
    val held = heightened(shown, inRow = false)
    // a pressed row is a finger high whatever it asks
    val low = held.exists((p, inRow) => !inRow && WidgetStep.tall(p) < pressedHeight && pressed(p))
    val over = outgrown.getOrElse(held.exists((p, inRow) =>
      measured(p, points, wide, if (inRow) 0.0 else pressedHeight, 1.0, inRow) > WidgetStep.tall(p) + 0.5))
    !low && !over && drawn(view.expanded).contains(shown) &&
      held.size == heightened(view.expanded, inRow = false).size
  }

  private def pressed(node: WidgetNode): Boolean = WidgetNode.core(node) match {
    case WidgetNode.Row(_, _, tap, _, _) => tap.nonEmpty
    case WidgetNode.Column(_, _, tap, _) => tap.nonEmpty
    case _ => false
  }

  // the parts of `node` with a least height, each at the size its words are drawn, and whether it is in a row
  private def heightened(node: WidgetNode, inRow: Boolean): Vector[(WidgetNode, Boolean)] = node match {
    case WidgetNode.Heightened(_, inner) =>
      val own = if (WidgetStep.tall(node) > 0.0) Vector(node -> inRow) else Vector.empty
      own ++ heightened(WidgetNode.core(inner), inRow)
    case WidgetNode.Scaled(by, inner) => heightened(inner, inRow).map((p, r) => WidgetNode.Scaled(by, p) -> r)
    case WidgetNode.Shadowed(inner) => heightened(inner, inRow)
    case WidgetNode.Animated(_, inner) => heightened(inner, inRow)
    case WidgetNode.Row(parts, _, _, _, _) => parts.flatMap(p => heightened(p, inRow = true))
    case WidgetNode.Column(parts, _, _, _) => parts.flatMap(p => heightened(p, inRow = false))
    case WidgetNode.Items(rows, _) => rows.take(firstRows).flatMap(p => heightened(p, inRow = false))
    case _ => Vector.empty
  }

  /** How high `node` is drawn, in dp, `wide` across, a pressed row or column of a column `pressed` high at least. */
  def height(node: WidgetNode, points: Double => Double, wide: Double = width, pressed: Double = pressedHeight): Double =
    measured(node, points, wide, pressed, 1.0, inRow = false)

  /** The parts of the column `node` is, as many of the first as fit in `most` dp, one at least; `tall` a node's
    * height, asked few times, as it may be drawn to be measured. */
  private def trimmed(node: WidgetNode, most: Double, tall: WidgetNode => Double): WidgetNode = node match {
    case WidgetNode.Scaled(by, inner) =>
      WidgetNode.Scaled(by, trimmed(inner, most, n => tall(WidgetNode.Scaled(by, n))))
    case WidgetNode.Animated(motion, inner) =>
      WidgetNode.Animated(motion, trimmed(inner, most, n => tall(WidgetNode.Animated(motion, n))))
    case WidgetNode.Heightened(least, inner) =>
      WidgetNode.Heightened(least, trimmed(inner, most, n => tall(WidgetNode.Heightened(least, n))))
    case WidgetNode.Column(parts, gap, tap, ground) if parts.size > 1 && tall(node) > most =>
      // the most that fits is between the two: one is always kept, and all of them do not fit
      var kept = 1
      var over = parts.size
      while (over - kept > 1) {
        val half = (kept + over) / 2
        if (tall(WidgetNode.Column(parts.take(half), gap, tap, ground)) <= most) kept = half else over = half
      }
      WidgetNode.Column(undivided(parts.take(kept)), gap, tap, ground)
    case other => other
  }

  private def measured(node: WidgetNode, points: Double => Double, wide: Double, pressed: Double, scale: Double,
                       inRow: Boolean): Double = node match {
    case WidgetNode.Text(words, style, _, lines, _) =>
      val size = points(WidgetText.points(style) * scale)
      val most = if (lines <= 0) Int.MaxValue else lines
      // about half its size across a letter: how many lines the words take
      val taken = if (most == 1) 1 else math.max(1, math.ceil(words.length * size * 0.55 / math.max(1.0, wide)).toInt)
      size * lineHeight(words) * math.min(most, taken)
    case WidgetNode.Picture(_, size, _) => size
    case WidgetNode.Row(every, _, tap, ground, _) =>
      val parts = WidgetNode.beside(every)
      val room = ground.fold(0.0)(_.rise * 2.0)
      val fixed = parts.map(p => across(p)).sum + ground.fold(0.0)(_.side * 2.0)
      val tall = parts.map(p => measured(p, points, math.max(1.0, wide - fixed), pressed, scale, inRow = true))
      box(if (tall.isEmpty) 0.0 else tall.max, room, tap.nonEmpty && !inRow, pressed)
    case WidgetNode.Column(parts, gap, tap, ground) =>
      val room = ground.fold(0.0)(_.rise * 2.0)
      val across = math.max(1.0, wide - ground.fold(0.0)(_.side * 2.0))
      val tall = parts.map(p => measured(p, points, across, pressed, scale, inRow = false)).sum
      val between = parts.indices.count(i => WidgetStep.apart(parts, i)) * WidgetStep.gap(gap)
      box(tall + between, room, tap.nonEmpty && !inRow, pressed)
    case WidgetNode.Button(label, _, _) => math.max(32.0, points(14.0) * lineHeight(label) + 12.0)
    case WidgetNode.Items(rows, _) =>
      measured(WidgetNode.Column(rows.take(firstRows), 8.0), points, wide, pressed, scale, inRow)
    case WidgetNode.Spacer => 0.0
    case WidgetNode.Scaled(by, inner) => measured(inner, points, wide, pressed, scaled(scale, by), inRow)
    case WidgetNode.Shadowed(inner) => measured(inner, points, wide, pressed, scale, inRow)
    // as high as it stands: it moves by its drawing alone
    case WidgetNode.Animated(_, inner) => measured(inner, points, wide, pressed, scale, inRow)
    case WidgetNode.Divider => WidgetStep.divider
    // the whole of it, a tap's frame and a card's room in it
    case WidgetNode.Heightened(least, inner) =>
      math.max(WidgetNode.height(least), measured(inner, points, wide, pressed, scale, inRow))
  }

  private def box(inner: Double, room: Double, tapped: Boolean, pressed: Double): Double =
    if (tapped) math.max(pressed, inner + room) else inner + room

  // the width a row's picture takes from the words beside it
  private def across(node: WidgetNode): Double = node match {
    case WidgetNode.Picture(_, size, _) => size
    case WidgetNode.Scaled(_, inner) => across(inner)
    case WidgetNode.Shadowed(inner) => across(inner)
    case WidgetNode.Animated(_, inner) => across(inner)
    case WidgetNode.Heightened(_, inner) => across(inner)
    case _ => 0.0
  }

  private def scaled(outer: Double, by: Double): Double = WidgetNode.scale(outer * WidgetNode.scale(by))

  private def cost(tapped: Boolean, grounded: Boolean): Int = 1 + (if (tapped) 1 else 0) + (if (grounded) 1 else 0)

  private def cut(words: String): String = if (words.length <= mostWords) words else words.take(mostWords - 1) + "\u2026"

  // the words in `node`, one after another, no further down than a view that can be drawn at all goes
  private def said(node: WidgetNode, deep: Int = 0): String =
    if (deep > 64) ""
    else node match {
      case WidgetNode.Text(words, _, _, _, _) => words
      case WidgetNode.Button(label, _, _) => label
      case WidgetNode.Row(parts, _, _, _, _) => joined(parts, deep)
      case WidgetNode.Column(parts, _, _, _) => joined(parts, deep)
      case WidgetNode.Items(rows, _) => joined(rows.take(firstRows), deep)
      case WidgetNode.Scaled(_, inner) => said(inner, deep + 1)
      case WidgetNode.Shadowed(inner) => said(inner, deep + 1)
      case WidgetNode.Animated(_, inner) => said(inner, deep + 1)
      case WidgetNode.Heightened(_, inner) => said(inner, deep + 1)
      case _ => ""
    }

  private def joined(parts: Vector[WidgetNode], deep: Int): String =
    parts.map(p => said(p, deep + 1)).filter(_.nonEmpty).mkString(" ")

  /** How high a line of `words` is to its size, with no font padding (a notice's layouts have none): the font's ascent
    * and descent, which for Android's own Latin, Greek and Cyrillic come to 1.17, and for the scripts Android draws
    * from a font of their own (it makes the line as high as that one asks) to about 1.5 at the most. */
  private def lineHeight(words: String): Double = if (words.exists(tall)) 1.5 else 1.2

  // Hebrew and Arabic to the scripts of South and South East Asia, Chinese, Japanese and Korean, and their forms
  private def tall(c: Char): Boolean = (c >= '\u0590' && c <= '\u1cff') || (c >= '\u2e80' && c <= '\ud7ff') ||
    (c >= '\uf900' && c <= '\ufdff') || (c >= '\ufe70' && c <= '\uffef')
}
