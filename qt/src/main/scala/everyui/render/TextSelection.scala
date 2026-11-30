package everyui.render

import everyui.markdown.{SelectedPart, SelectionCopy}
import everyui.qt.{Abi, Host, Ids}

/** Words selected with the pointer, Qt edition: the layer selects them (a drag across words that can be selected, a
  * double click's word, a third click's node, Shift and a click carrying it on: everyui_qt.cpp) and lights them; here
  * they are read and copied, as the web's page copies its selection.
  *
  * Ctrl+C (or Ctrl+Insert, or a keyboard's Copy key) that nothing in the app took copies them: where they lie in views
  * that say what they are when copied (`Component.copyAs`), as clean HTML and plain prose, from the outline of the
  * selection the layer gives (`SelectedPart`, read as `SelectionCopy` reads it, as `RichCopy` copies on the web);
  * elsewhere as the words. */
object TextSelection {
  /** The layer's word that a press went down on words that can be selected, told to `Pointer.pressedText` (a list's row
    * is not dragged from there): heard once the first view says its words can be selected. */
  lazy val heard: Unit = Host.onWindow(Ids.WordsPressed, (_, _, _) => everyui.event.Pointer.pressedText())

  /** The words selected, each node's a line apart; "" for none. */
  def text(): String = Host.getStr(0L, Ids.WordsText)

  /** `name`, pressed now with the modifiers held, copying the words selected where there are any: Ctrl+C, Ctrl+Insert
    * or the Copy key, unless a field with the focus has words of its own chosen to copy. Whether it copied them. */
  def copyKey(name: String): Boolean = {
    val held = Host.modifierBits & 15
    val copies = name == "Copy" || (held == 1 && (name.toLowerCase == "c" || name == "Insert"))
    copies && Abi.eui_get_i32(0L, Ids.Selected) == 0 && Platform.selectsText() && Platform.clipboard() && {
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

  /** The selection as HTML and as text, where it touches views that say how they copy; else None. */
  def selection(): Option[(String, String)] = SelectedPart.parse(Host.getStr(0L, Ids.WordsCopy)).flatMap(SelectionCopy(_))
}
