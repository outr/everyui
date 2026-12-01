package everyui.render

import javafx.event.EventHandler
import javafx.scene.Node
import javafx.scene.control.Tooltip
import javafx.scene.input.MouseEvent

/** The platform's plain tip over a node, its JavaFX `Tooltip` made only as the pointer first comes over it. A `Tooltip`
  * is a popup window's worth of objects (about 46 KB of the FX thread's, with what installing it makes), and every
  * chat message's time label made one up front; until the pointer comes, the node holds its words and this handler.
  * JavaFX shows a tip on a hovering pointer alone (not on the focus, nor a touch held), and its wait begins with the
  * moves after the pointer comes over the node, so a tip made as it comes shows as one made before. */
final class LazyTip private (node: Node, private var words: String) extends EventHandler[MouseEvent] {
  // the tip, once the pointer has come
  private var tip: Tooltip = null

  def handle(e: MouseEvent): Unit = if (tip == null) {
    tip = new Tooltip(words)
    Tooltip.install(node, tip)
  }

  private def say(to: String): Unit = if (to != words) {
    words = to
    if (tip != null) tip.setText(to)
  }

  private def remove(): Unit = {
    node.removeEventHandler(MouseEvent.MOUSE_ENTERED, this)
    if (tip != null) Tooltip.uninstall(node, tip)
    node.getProperties.remove(LazyTip.key)
  }
}

object LazyTip {
  private val key = "everyui.tip"

  /** `words` as `node`'s plain tip, made as the pointer first comes over it; "" takes it away. */
  def set(node: Node, words: String): Unit = of(node) match {
    case Some(t) => if (words.isEmpty) t.remove() else t.say(words)
    case None => if (words.nonEmpty) {
      val t = new LazyTip(node, words)
      node.getProperties.put(key, t)
      node.addEventHandler(MouseEvent.MOUSE_ENTERED, t)
    }
  }

  /** The words of `node`'s plain tip, made or not: "" where it has none. */
  def words(node: Node): String = of(node).map(_.words).getOrElse("")

  /** Whether `node`'s tip has been made (the pointer has come over it). */
  def made(node: Node): Boolean = of(node).exists(_.tip != null)

  // its tip, where it has one (a node with no properties is asked without making them)
  private def of(node: Node): Option[LazyTip] = if (!node.hasProperties) None else node.getProperties.get(key) match {
    case t: LazyTip => Some(t)
    case _ => None
  }
}
