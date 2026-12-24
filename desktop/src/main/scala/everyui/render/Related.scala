package everyui.render

import javafx.scene.{AccessibleAttribute, Node, Parent}
import javafx.scene.text.Text

/** A node of EveryUI's whose label and description may be other nodes on the screen (`Component.labelledBy`,
  * `describedBy`), said to a screen reader as JavaFX lets them be. JavaFX relates a node to its label through its own
  * `Label.labelFor` alone, which sets a field of the node out of reach: the node's accessible attribute
  * `LABELED_BY`, which is what that field answers, is answered here instead. macOS says it as the node's title element
  * (`AXTitleUIElement`, for every node); Windows takes the label's words as the name of a node with none of its own,
  * and of a field always (JavaFX names a text field, a box of lines and a combo box by their label alone). JavaFX has
  * no relation for a description: the words of what describes the node are said after its own help text (`HELP`:
  * macOS's `AXHelp`, Windows' help text), as they stand when a reader asks, as the web reads `aria-describedby`'s.
  * A node a reader passes over (`setReaderHidden`, what a dialog covers) is left out of the children its parent gives a
  * reader (`CHILDREN`), with all it holds. One of a set says whether it is the one chosen (`SELECTED`: a tab in front,
  * which macOS and Windows read from it for a tab item), as `Semantics.selected` says, and one that opens something
  * whether that is open (`EXPANDED`), as `Semantics.expanded` does. */
trait Related {
  // what labels it and what describes it, null for nothing
  private[render] var labeller: Node = null
  private[render] var describer: Node = null
  // whether a reader passes over it, with all it holds (`setReaderHidden`: what a dialog covers)
  private[render] var readerHidden: Boolean = false
  // whether it is the one chosen of its set (`Semantics.selected`: a tab in front), None where it says nothing of it
  private[render] var chosen: Option[Boolean] = None
  // whether what it opens is open (`Semantics.expanded`: a menu's entry with a submenu), None where it opens nothing
  private[render] var expanded: Option[Boolean] = None

  /** What JavaFX is told of `attribute`, where `asked` is what the node would say of itself: each class overrides
    * `queryAccessibleAttribute` with this, its own super call given as `asked`. */
  protected def answered(attribute: AccessibleAttribute, asked: => Object): Object = attribute match {
    case AccessibleAttribute.LABELED_BY if labeller != null => labeller
    case AccessibleAttribute.SELECTED if chosen.nonEmpty => java.lang.Boolean.valueOf(chosen.get)
    case AccessibleAttribute.EXPANDED if expanded.nonEmpty => java.lang.Boolean.valueOf(expanded.get)
    case AccessibleAttribute.HELP if describer != null => Related.joined(asked, Related.wordsOf(describer))
    case AccessibleAttribute.CHILDREN => asked match {
      case kids: java.util.List[?] if Related.hides(kids) => Related.shown(kids)
      case other => other
    }
    case _ => asked
  }
}

object Related {
  /** The words of `n` as a reader would be told them in its place: its accessible text where it has one, a text's
    * words, a paragraph's runs', or else the words of what it holds and shows, in order. */
  def wordsOf(n: Node): String = {
    val own = n.getAccessibleText
    if (own != null && own.nonEmpty) own
    else n match {
      case t: Text => Option(t.getText).getOrElse("")
      case f: RichFlow => f.text
      case p: Parent =>
        val kids = p.getChildrenUnmodifiable
        (0 until kids.size).map(kids.get).filter(_.isVisible).map(wordsOf).map(_.trim).filter(_.nonEmpty).mkString(" ")
      case _ => ""
    }
  }

  // whether any of `kids` is passed over by a reader
  private def hides(kids: java.util.List[?]): Boolean = {
    var i = 0
    var found = false
    while (!found && i < kids.size) {
      found = kids.get(i) match {
        case r: Related => r.readerHidden
        case _ => false
      }
      i += 1
    }
    found
  }

  // `kids` but those a reader passes over
  private def shown(kids: java.util.List[?]): javafx.collections.ObservableList[Node] = {
    val all = javafx.collections.FXCollections.observableArrayList[Node]()
    kids.forEach {
      case r: Related if r.readerHidden => ()
      case n: Node => all.add(n)
      case _ => ()
    }
    all
  }

  // a help text and the words after it, either of which may be nothing
  private def joined(help: Object, words: String): String = {
    val own = help match {
      case s: String => s.trim
      case _ => ""
    }
    val after = words.trim
    if (own.isEmpty) after else if (after.isEmpty || after == own) own else own + ". " + after
  }
}
