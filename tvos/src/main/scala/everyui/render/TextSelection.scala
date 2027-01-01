package everyui.render

import everyui.i18n.Words
import everyui.markdown.{SelectedPart, SelectionCopy}
import everyui.tvos.{uiOnWords, uiWordsOutline, uiWordsText}

/** Words selected on an iPhone or an iPad: the runtime selects them (a word held or tapped twice, handles, the system's
  * edit menu, a trackpad's drag: swift/runtime/WordsRuntime.swift), lights them and asks here for what is copied, as the
  * desktop's selection is read: where they lie in views that say what they are when copied (`Component.copyAs`), as
  * clean HTML and plain prose from the outline of the selection (`SelectedPart`, read as `SelectionCopy` reads it);
  * elsewhere as the words. Nothing is selected on an Apple TV. */
object TextSelection {
  private var heard = false

  /** The edit menu and its Copy answered, once the first view says its words can be selected. */
  def hear(): Unit = if (!heard) {
    heard = true
    uiOnWords(() => copy(), () => List(Words("chat.copy"), Words("selectAll")))
  }

  /** The words selected, each label's a line apart; "" for none. */
  def text(): String = uiWordsText()

  /** The selection as HTML and as text, where it touches views that say how they copy; else None. */
  def selection(): Option[(String, String)] = outline(uiWordsOutline()) match {
    case Some(top) => SelectionCopy(top)
    case None => None
  }

  private def copy(): Unit = {
    val words = text()
    if (words.nonEmpty) selection() match {
      case Some(both) => Platform.copyRich(both._1, both._2)
      case None => Platform.copyText(words)
    }
  }

  // the outline the runtime gives, four words a line of it ("o" a node opened, "c" closed, "w" words with their marks
  // and link, "x" a node left out), read into its top node
  private def outline(lines: List[String]): Option[SelectedPart] = {
    val all = lines.toVector
    // the nodes open, innermost first: what each is when copied, and what it holds so far, newest first
    var tags: List[String] = Nil
    var held: List[List[SelectedPart]] = Nil
    var top: Option[SelectedPart] = None
    var i = 0
    while (i + 3 < all.size) {
      val kind = all(i)
      var made: Option[SelectedPart] = None
      if (kind == "o") {
        tags = all(i + 1) :: tags
        held = Nil :: held
      }
      else if (kind == "w") made = Some(SelectedPart.words(all(i + 1), all(i + 2), all(i + 3)))
      else if (kind == "x") made = Some(SelectedPart.node(all(i + 1), false, Nil))
      else if (tags.nonEmpty) {
        made = Some(SelectedPart.node(tags.head, true, held.head.reverse))
        tags = tags.tail
        held = held.tail
      }
      made match {
        case Some(part) =>
          if (held.isEmpty) top = Some(part) else held = (part :: held.head) :: held.tail
        case None => ()
      }
      i += 4
    }
    top
  }
}
