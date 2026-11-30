package everyui.render

import everyui.markdown.{SelectedPart, SelectionCopy}
import javafx.geometry.Point2D
import javafx.scene.control.TextInputControl
import javafx.scene.effect.{Blend, BlendMode, ColorInput, Effect}
import javafx.scene.input.{MouseButton, MouseEvent}
import javafx.scene.layout.Pane
import javafx.scene.paint.Color
import javafx.scene.text.Text
import javafx.scene.{Cursor, Node, Scene}

import scala.collection.mutable

/** Words selected with the pointer, JavaFX edition, as a browser selects a page's and the Qt layer does
  * (everyui_qt.cpp): a drag from words that can be selected (`Component.selectable`) selects them, across lines and on
  * into the next such words in the tree's order (a chat's messages: VirtualList puts its rows in the order they read as
  * one is pressed); a double click selects a word and a third click the node's words, a drag after either going on by
  * them; Shift with a click carries the selection on to it. Words can be selected where the nearest node over them (or
  * they themselves) that says either is selectable rather than one that hears a click (a button keeps its words its
  * own), as CSS's user-select is inherited, and the I-beam shows over them. A press elsewhere lets the selection go, but
  * for one on what hears a click, which leaves it, as a browser's unselectable button does; so do a link pressed (a link
  * is followed only where its press went down too, as JavaFX clicks only what was pressed), a field taking the focus and
  * words chosen in a field. The selection is lit behind the letters in the platform's accent.
  *
  * The words are a `Text`'s (a `TextView`'s, places among its words as it lays them out) or a `RichFlow`'s (a
  * `RichText`'s, a picture one place among them); what is under the pointer is found as the Qt layer finds its widgets,
  * the topmost node whose box holds it, so a press between letters is on the words. Ctrl+C (Cmd+C on a Mac), Ctrl+Insert
  * or the Copy key that nothing in the app took copies them (`Platform.untaken`): where they lie in views that say what
  * they are when copied (`Component.copyAs`), as clean HTML and plain prose from the outline of the selection
  * (`SelectedPart`, read as `SelectionCopy` reads it, as `RichCopy` copies on the web); elsewhere as the words. */
object TextSelection {
  /** The node properties that say its words can be selected, that it hears a click, and what it is when copied. */
  private[render] val selectableKey = "everyui-selectable"
  private[render] val clickKey = "everyui-click"
  private[render] val copyAsKey = "everyui-copy-as"
  // the I-beam put on words (taken back where they can no longer be selected), and a Text's light over its own effect
  private[render] val beamKey = "everyui-beam"
  private val litKey = "everyui-lit"
  private val reshapedKey = "everyui-lit-heard"

  /** The selection's light: the platform's accent, as a browser lights a selection in the system's highlight. */
  lazy val highlight: Color = {
    val accent = try javafx.application.Platform.getPreferences.getAccentColor catch { case _: Throwable => null }
    val c = if (accent == null) Color.web("#0096c9") else accent
    Color.color(c.getRed, c.getGreen, c.getBlue, 0.4)
  }

  // a place among a node's words as they are laid out; `null` for none
  private type Spot = (Node, Int)
  private val nowhere: Spot = (null, 0)
  private var anchor: Spot = nowhere
  private var focus: Spot = nowhere
  // the word, or the node's words, a double or third click chose: a drag from it keeps it
  private var from: Spot = nowhere
  private var to: Spot = nowhere
  // what a drag goes on by: 0 letters, 1 words, 2 nodes' words
  private var unit = 0
  private var dragging = false
  // the anchor's and the focus's words as they were: changed, the selection goes
  private var anchorKnown: Node = null
  private var anchorWords = ""
  private var focusKnown: Node = null
  private var focusWords = ""
  private var relighting = false
  // the nodes drawn with some of the selection, and how much
  private val lit = mutable.LinkedHashMap.empty[Node, (Int, Int)]
  private var heardIn: Scene = null

  /** The window's pointer heard for the selection, once the first view says its words can be selected. */
  def hear(): Unit = if (Host.scene != null && !(Host.scene eq heardIn)) {
    val scene = Host.scene
    heardIn = scene
    // before anything in the window hears the press: a list's row is then not dragged from words
    scene.addEventFilter(MouseEvent.MOUSE_PRESSED, (e: MouseEvent) => if (e.getButton == MouseButton.PRIMARY) pressed(e))
    scene.addEventFilter(MouseEvent.MOUSE_DRAGGED, (e: MouseEvent) => if (dragging) {
      if (e.isPrimaryButtonDown) dragged(new Point2D(e.getSceneX, e.getSceneY))
      else dragging = false
    })
    scene.addEventFilter(MouseEvent.MOUSE_RELEASED, (e: MouseEvent) => if (e.getButton == MouseButton.PRIMARY) dragging = false)
    scene.addEventFilter(MouseEvent.MOUSE_MOVED, (e: MouseEvent) => {
      if (dragging && !e.isPrimaryButtonDown) dragging = false   // let go outside the window
      beamOver(e.getPickResult.getIntersectedNode)
    })
    // a field taking the focus takes the selection, as a browser's does (but not from a drag still selecting)
    scene.focusOwnerProperty.addListener((_, _, owner) => if (editor(owner) && anchor._1 != null && !dragging) letGo())
  }

  /** `node`'s words, and those under it, selected by the pointer where it is `on`. */
  def setSelectable(node: Node, on: Boolean): Unit = {
    if (on) hear()
    if (on) node.getProperties.put(selectableKey, java.lang.Boolean.TRUE)
    else if (node.hasProperties) node.getProperties.remove(selectableKey)
    if (anchor._1 != null) relight()
  }

  /** What `node` is when selected words are copied (`Component.copyAs`). */
  def setCopyAs(node: Node, tag: String): Unit =
    if (tag.nonEmpty) node.getProperties.put(copyAsKey, tag)
    else if (node.hasProperties) node.getProperties.remove(copyAsKey)

  /** Every word under `node` selected, from its first words' start to its last's end, as the browser's Select All
    * selects a page's; none where it has none that can be selected. */
  def selectAll(node: Node): Unit = {
    hear()
    val under = mutable.ArrayBuffer.empty[Node]
    wordsUnder(node, selectability(node.getParent), under)
    if (under.isEmpty) letGo()
    else {
      anchor = (under.head, 0)
      focus = (under.last, laidText(under.last).length)
      unit = 0
      dragging = false
      relight()
    }
  }

  /** Whether words are selected and the selection reaches into `node`. */
  def holds(node: Node): Boolean = lit.keysIterator.exists { n =>
    var at = n
    while (at != null && !(at eq node)) at = at.getParent
    at != null
  }

  /** Words chosen in `field` take the selection, as a browser's do. */
  def chosenIn(field: TextInputControl): Unit =
    field.selectionProperty.addListener((_, _, chosen) => if (chosen.getLength > 0) letGo())

  /** The selection let go, as a press elsewhere lets it go. */
  def letGo(): Unit = if (anchor._1 != null || lit.nonEmpty) {
    anchor = nowhere
    focus = nowhere
    dragging = false
    unit = 0
    relight()
    // and nothing of the words it was in held on to
    from = nowhere
    to = nowhere
    anchorKnown = null
    focusKnown = null
    anchorWords = ""
    focusWords = ""
  }

  /** `node`'s words changed or were laid out again: the selection drawn again soon, once for all that changed at once,
    * and let go where the words it starts or ends in are no longer those it was made in. */
  def touched(node: Node): Unit =
    if (!relighting && (lit.contains(node) || (anchor._1 eq node) || (focus._1 eq node))) {
      relighting = true
      javafx.application.Platform.runLater(() => {
        relighting = false
        relight(touched = true)
      })
    }

  /** The words selected, each node's a line apart; "" for none. */
  def text(): String =
    if (lit.isEmpty) ""
    else selectableOrder().filter(lit.contains).map(n => pieces(n, lit(n)).map(_._1).mkString).mkString("\n")

  /** The selection as HTML and as text, where it touches views that say how they copy; else None. */
  def selection(): Option[(String, String)] =
    if (lit.isEmpty || Host.root == null) None else outline(Host.root).flatMap(SelectionCopy(_))

  /** `name`, pressed now with the modifiers held, copying the words selected where there are any: Ctrl+C (Cmd+C on a
    * Mac), Ctrl+Insert or the Copy key, unless a field has words of its own chosen to copy. Whether it copied them. */
  def copyKey(name: String): Boolean = {
    val held = Platform.modifiers()
    val primary = if (Platform.commandKey()) held.meta && !held.ctrl else held.ctrl && !held.meta
    val copies = name == "Copy" || (primary && !held.alt && !held.shift && (name.toLowerCase == "c" || name == "Insert"))
    val fieldChose = Host.scene != null && (Host.scene.getFocusOwner match {
      case f: TextInputControl => f.getSelection.getLength > 0
      case _ => false
    })
    copies && !fieldChose && Platform.selectsText() && Platform.clipboard() && {
      val words = text()
      words.nonEmpty && {
        selection() match {
          case Some((html, plain)) => Platform.copyRich(html, plain)
          case None => Platform.copyText(words)
        }
        true
      }
    }
  }

  // ---- what is under the pointer, and what it says -------------------------------------------------------------------

  private def shown(n: Node): Boolean = n.isVisible && n.getOpacity > 0.0

  // whether `n` is a node of words: a paragraph of runs, or a Text of its own (not a run's in a paragraph)
  private def words(n: Node): Boolean = n match {
    case _: RichFlow => true
    case t: Text => !t.getParent.isInstanceOf[RichFlow]
    case _ => false
  }

  private def editor(n: Node): Boolean = {
    var at = n
    while (at != null && !at.isInstanceOf[TextInputControl]) at = at.getParent
    at != null
  }

  // what `n` says of its own: words that can be selected (1), something that hears a click (0), or neither (-1); the
  // window's root, heard for a click anywhere in it, is no button, as a page's body that hears one is none
  private def says(n: Node): Int =
    if (!n.hasProperties) -1
    else if (n.getProperties.get(selectableKey) == java.lang.Boolean.TRUE) 1
    else if (n.getProperties.containsKey(clickKey) && !(n eq Host.root)) 0
    else -1

  // what a press on `n` meets, as the nearest node over it (or it) that says
  private def selectability(n: Node): Int = {
    var at = n
    var said = -1
    while (at != null && said < 0) {
      said = says(at)
      at = at.getParent
    }
    said
  }

  // a node's own box in the window's coordinates
  private def boxOf(n: Node): javafx.geometry.Bounds = n.localToScene(n.getLayoutBounds)

  // the topmost node shown whose box holds the window's point `p`, as the Qt layer finds its widget under the pointer
  // (a press between a Text's letters is on its words, not what is behind them); a node's clip hides what is outside it
  private[everyui] def nodeAt(p: Point2D): Node = if (Host.root == null) null else under(Host.root, p)

  // (`p` in the coordinates of what holds `n`, the window's for the root; nothing under a node whose bounds, its
  // children's with them, are away from it is looked at)
  private def under(n: Node, p: Point2D): Node = if (!shown(n) || n.isMouseTransparent) null else {
    val local = n.parentToLocal(p)
    if (local == null || !n.getBoundsInLocal.contains(local) || (n.getClip != null && !n.getClip.contains(local))) null
    else {
      val inside = n match {
        case _: RichFlow | _: TextInputControl => null
        case pane: Pane =>
          val kids = pane.getChildren
          var hit: Node = null
          var i = kids.size - 1
          while (hit == null && i >= 0) {
            hit = under(kids.get(i), local)
            i -= 1
          }
          hit
        case _ => null
      }
      if (inside != null) inside else if (n.getLayoutBounds.contains(local)) n else null
    }
  }

  // the nodes of words under `n` (`over` what the nodes over it say) that can be selected, shown, in the tree's order
  private def wordsUnder(n: Node, over: Int, out: mutable.ArrayBuffer[Node]): Unit = if (n != null && shown(n)) {
    val said = says(n)
    val here = if (said >= 0) said else over
    n match {
      case f: RichFlow => if (here == 1 && f.laid.nonEmpty) out += f
      case t: Text => if (here == 1 && t.getText != null && t.getText.nonEmpty) out += t
      case _: TextInputControl => ()
      case pane: Pane => pane.getChildren.forEach(c => wordsUnder(c, here, out))
      case _ => ()
    }
  }

  private def selectableOrder(): mutable.ArrayBuffer[Node] = {
    val out = mutable.ArrayBuffer.empty[Node]
    if (Host.root != null) wordsUnder(Host.root, -1, out)
    out
  }

  // a node's words as they are laid out (a picture one place, an en space)
  private def laidText(n: Node): String = n match {
    case f: RichFlow => f.laid.map(r => if (r._1.image.nonEmpty) " " else r._2).mkString
    case t: Text => if (t.getText == null) "" else t.getText
    case _ => ""
  }

  private def before(order: mutable.ArrayBuffer[Node], a: Spot, b: Spot): Boolean = {
    val i = order.indexOf(a._1)
    val j = order.indexOf(b._1)
    i < j || (i == j && a._2 < b._2)
  }

  // the place among `n`'s words nearest the window's point `p`: between two letters, or (`on`) the letter under it; on
  // the line across from it, the first above it, and past the last line its end
  private def wordsAt(n: Node, p: Point2D, on: Boolean): Int = {
    val length = laidText(n).length
    val b = n.getLayoutBounds
    val q = n.sceneToLocal(p)
    if (q.getY >= b.getMaxY) length
    else {
      val at = new Point2D(q.getX, math.max(q.getY, b.getMinY + 0.5))
      val hit = n match {
        case f: RichFlow => f.hitTest(at)
        case t: Text => t.hitTest(at)
        case _ => null
      }
      if (hit == null) 0 else math.max(0, math.min(length, if (on) hit.getCharIndex else hit.getInsertionIndex))
    }
  }

  // where among the words `order` holds the window's point `p` falls: in the words under it, else in the last of them it
  // is not before (above it, or across from it and before its start), at the place nearest it there, or at its end where
  // it is below it; at the first one's start where it is before them all
  private def spotAt(order: mutable.ArrayBuffer[Node], p: Point2D, on: Boolean): Spot = {
    // the words under it first, whatever the order: a list puts its rows in reading order only once a press is heard
    var i = order.size - 1
    while (i >= 0) {
      if (boxOf(order(i)).contains(p)) return (order(i), wordsAt(order(i), p, on))
      i -= 1
    }
    var s = nowhere
    order.foreach { n =>
      val b = boxOf(n)
      if (!(p.getY < b.getMinY || (p.getY < b.getMaxY && p.getX < b.getMinX)))
        s = (n, if (p.getY >= b.getMaxY) laidText(n).length else wordsAt(n, p, on))
    }
    if (s._1 == null && order.nonEmpty) (order.head, 0) else s
  }

  // the word, or the space between words, that the letter at `at` is in
  private def wordAround(text: String, at: Int): (Int, Int) =
    if (text.isEmpty) (0, 0)
    else {
      val i = math.max(0, math.min(text.length - 1, at))
      val words = java.text.BreakIterator.getWordInstance
      words.setText(text)
      val end = words.following(i)
      val start = words.preceding(i + 1)
      (math.max(0, start), if (end == java.text.BreakIterator.DONE) text.length else end)
    }

  // whether the press at `p` on `n` is on a link among its words (a run's that follows a click), as the pick found it
  private def linked(n: Node, picked: Node): Boolean = n.isInstanceOf[RichFlow] && {
    var at = picked
    while (at != null && !(at eq n) && at.getOnMouseClicked == null) at = at.getParent
    at != null && !(at eq n)
  }

  // ---- the pointer -------------------------------------------------------------------------------------------------

  // a press of the primary button: words selected from there, or carried on to there (Shift), a word chosen (a double
  // click) or the node's words (a third); else the selection let go, or left
  private def pressed(e: MouseEvent): Unit = {
    val p = new Point2D(e.getSceneX, e.getSceneY)
    val target = nodeAt(p)
    if (target != null && editor(target)) letGo()
    else {
      var on = if (target == null) -1 else selectability(target)
      // a link in the words is a click: the selection goes, as a browser's does; and a finger's tap selects nothing
      if (on == 1 && (linked(target, e.getPickResult.getIntersectedNode) || e.isSynthesized)) on = -1
      if (on < 0) letGo()
      if (on == 1) {
        val order = selectableOrder()
        if (order.nonEmpty) {
          everyui.event.Pointer.pressedText()
          val clicks = math.min(3, math.max(1, e.getClickCount))
          val s = spotAt(order, p, clicks >= 2)
          if (clicks == 2) {
            val w = wordAround(laidText(s._1), s._2)
            from = (s._1, w._1)
            to = (s._1, w._2)
            unit = 1
          }
          else if (clicks == 3) {
            from = (s._1, 0)
            to = (s._1, laidText(s._1).length)
            unit = 2
          }
          else {
            unit = 0
            if (!e.isShiftDown || anchor._1 == null || order.indexOf(anchor._1) < 0) anchor = s
            focus = s
          }
          if (unit != 0) {
            anchor = from
            focus = to
          }
          dragging = true
          relight()
        }
      }
    }
  }

  // the primary button moved held to the window's point `p`: the focus carried there, by letters, words or nodes' words
  private def dragged(p: Point2D): Unit = {
    val order = selectableOrder()
    if (order.nonEmpty) {
      val s = spotAt(order, p, unit != 0)
      if (unit == 0) focus = s
      else if (order.indexOf(from._1) >= 0) {
        val text = laidText(s._1)
        val w = wordAround(text, s._2)
        val start = if (unit == 1) (s._1, w._1) else (s._1, 0)
        val end = if (unit == 1) (s._1, w._2) else (s._1, text.length)
        if (before(order, start, from)) {
          anchor = to
          focus = start
        }
        else if (before(order, to, end)) {
          anchor = from
          focus = end
        }
        else {
          anchor = from
          focus = to
        }
      }
      relight()
    }
  }

  // the I-beam over words that can be selected, where the app gave them no pointer's shape of its own
  private def beamOver(picked: Node): Unit = {
    var at = picked
    while (at != null && !words(at)) at = at.getParent
    if (at != null) {
      val beam = selectability(at) == 1
      val mine = at.hasProperties && at.getProperties.containsKey(beamKey)
      if (beam && at.getCursor == null) {
        at.setCursor(Cursor.TEXT)
        at.getProperties.put(beamKey, java.lang.Boolean.TRUE)
      }
      else if (!beam && mine) {
        at.setCursor(null)
        at.getProperties.remove(beamKey)
      }
    }
  }

  // ---- the light -----------------------------------------------------------------------------------------------------

  // the selection drawn: each node of words from the anchor to the focus, in the order the words are, lit as far as the
  // selection holds it; none where the two are one place, or either has left the window, or (`touched`: words changed)
  // the words it starts or ends in are no longer those it was made in
  private def relight(touched: Boolean = false): Unit = {
    if (anchor._1 != null && focus._1 != null) {
      val anchorNow = laidText(anchor._1)
      val focusNow = laidText(focus._1)
      val changed = touched && (((anchorKnown eq anchor._1) && anchorWords != anchorNow) ||
        ((focusKnown eq focus._1) && focusWords != focusNow))
      anchorKnown = anchor._1
      anchorWords = anchorNow
      focusKnown = focus._1
      focusWords = focusNow
      if (changed || anchor._1.getScene == null || focus._1.getScene == null) {
        anchor = nowhere
        focus = nowhere
        dragging = false
      }
    }
    val now = mutable.LinkedHashMap.empty[Node, (Int, Int)]
    if (anchor._1 != null && focus._1 != null) {
      val order = selectableOrder()
      var a = order.indexOf(anchor._1)
      var f = order.indexOf(focus._1)
      if (a >= 0 && f >= 0) {
        var start = anchor
        var end = focus
        if (f < a || (f == a && end._2 < start._2)) {
          start = focus
          end = anchor
          val was = a
          a = f
          f = was
        }
        var i = a
        while (i <= f) {
          val n = order(i)
          val length = laidText(n).length
          val lo = if (i == a) math.max(0, math.min(length, start._2)) else 0
          val hi = if (i == f) math.max(0, math.min(length, end._2)) else length
          if (hi > lo) now(n) = (lo, hi)
          i += 1
        }
      }
    }
    lit.keysIterator.filterNot(now.contains).toList.foreach(n => light(n, 0, 0))
    // a Text's light drawn again each time, its lines where they are now; a paragraph's keeps itself in place
    now.foreach { case (n, r) => if (n.isInstanceOf[Text] || !lit.get(n).contains(r)) light(n, r._1, r._2) }
    lit.clear()
    lit ++= now
  }

  private def light(n: Node, lo: Int, hi: Int): Unit = n match {
    case f: RichFlow => f.setLit(lo, hi)
    case t: Text => lightText(t, lo, hi)
    case _ => ()
  }

  // a Text's selected words lit behind its letters: JavaFX draws no selection's ground for a Text, so the boxes of their
  // lines are flooded under it (an effect blending the Text over them, its own effect kept over them), until let go
  private def lightText(t: Text, lo: Int, hi: Int): Unit = {
    val current = t.getEffect
    val ours = t.hasProperties && (t.getProperties.get(litKey) eq current) && current != null
    val base: Effect = if (ours) current.asInstanceOf[Blend].getTopInput else current
    var ground: Effect = null
    if (hi > lo) RichFlow.boxes(t.rangeShape(lo, hi)).foreach { case (x, y, w, h) =>
      val box = new ColorInput(x, y, w, h, highlight)
      ground = if (ground == null) box else new Blend(BlendMode.SRC_OVER, ground, box)
    }
    if (ground == null) {
      if (ours) t.setEffect(base)
      if (t.hasProperties) t.getProperties.remove(litKey)
    }
    else {
      val blend = new Blend(BlendMode.SRC_OVER, ground, base)
      t.getProperties.put(litKey, blend)
      t.setEffect(blend)
      // laid out again (another width, another face): lit where its lines are then
      if (!t.getProperties.containsKey(reshapedKey)) {
        t.getProperties.put(reshapedKey, java.lang.Boolean.TRUE)
        t.layoutBoundsProperty.addListener((_, _, _) => if (lit.contains(t)) touched(t))
      }
    }
  }

  // ---- what is copied ------------------------------------------------------------------------------------------------

  // the selected words of a node, piece by piece as it was given them: each piece's words as they read (a joiner gone, a
  // picture its words) and the run it is in, none for a Text's
  private def pieces(n: Node, range: (Int, Int)): List[(String, everyui.text.TextRun)] = {
    val out = List.newBuilder[(String, everyui.text.TextRun)]
    def cut(laid: String, start: Int, run: everyui.text.TextRun, picture: String): Unit = {
      val a = math.max(range._1, start)
      val b = math.min(range._2, start + laid.length)
      if (b > a) {
        val piece = (if (picture != null) picture else laid.substring(a - start, b - start)).replace("⁠", "")
        if (piece.nonEmpty) out += ((piece, run))
      }
    }
    n match {
      case f: RichFlow =>
        var at = 0
        f.laid.foreach { case (run, words) =>
          val laid = if (run.image.nonEmpty) " " else words
          cut(laid, at, run, if (run.image.nonEmpty) run.text else null)
          at += laid.length
        }
      case _ => cut(laidText(n), 0, null, null)
    }
    out.result()
  }

  private def copyAs(n: Node): String =
    if (!n.hasProperties) "" else n.getProperties.get(copyAsKey) match {
      case s: String => s
      case _ => ""
    }

  // the nodes under `n`, which holds none of the selection, that say how they copy: the first such on each way down
  private def leftOut(n: Node): List[SelectedPart] =
    if (!shown(n)) Nil
    else if (copyAs(n).nonEmpty) List(SelectedPart.node(copyAs(n), taken = false, Nil))
    else n match {
      case _: RichFlow | _: TextInputControl => Nil
      case pane: Pane => pane.getChildren.toArray(Array.empty[Node]).toList.flatMap(leftOut)
      case _ => Nil
    }

  // the selection's outline under `n`: each node holding some of it, with what it is when copied and what it holds, and
  // in words the words selected, run by run, with their marks (b bold, i slanted, s struck, c code) and their link;
  // beside them, the nodes that say how they copy and hold none of it, left out (a list's items before the first
  // selected, from which it is numbered). None where it holds none.
  private def outline(n: Node): Option[SelectedPart] =
    if (!shown(n)) None
    else n match {
      case _ if words(n) =>
        lit.get(n).map { range =>
          SelectedPart.node(copyAs(n), taken = true, pieces(n, range).map { case (piece, run) =>
            if (run == null) SelectedPart.words(piece, "", "")
            else {
              val marks = (if (run.weight >= 600) "b" else "") + (if (run.italic) "i" else "") +
                (if (run.strike) "s" else "") + (if (run.family.toLowerCase.contains("mono")) "c" else "")
              SelectedPart.words(piece, marks, run.href)
            }
          })
        }
      case _: TextInputControl => None
      case pane: Pane =>
        val kids = pane.getChildren.toArray(Array.empty[Node]).toList
        val held = kids.map(outline)
        if (held.forall(_.isEmpty)) None
        else Some(SelectedPart.node(copyAs(n), taken = true, kids.zip(held).flatMap {
          case (_, Some(part)) => List(part)
          case (kid, None) => leftOut(kid)
        }))
      case _ => None
    }
}
