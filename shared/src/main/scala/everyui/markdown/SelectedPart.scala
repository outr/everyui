package everyui.markdown

/** A part of the outline of the words selected with the pointer, as a backend that selects words itself gives it to be
  * copied (`SelectionCopy`: the Qt layer's EUI_WORDS_COPY, JavaFX's TextSelection): a node, with what it is when copied
  * (`tag`, `Component.copyAs`), whether it holds any of the selection (`taken`; one that does not is there only to number
  * a list from its first item selected) and its `parts`; or a `piece` of words selected, with the marks of the run they
  * are in (b bold, i slanted, s struck, c code) and its link. */
final case class SelectedPart(piece: Boolean, tag: String, taken: Boolean, parts: List[SelectedPart], words: String,
                              marks: String, href: String)

object SelectedPart {
  def node(tag: String, taken: Boolean, parts: List[SelectedPart]): SelectedPart =
    SelectedPart(piece = false, tag, taken, parts, "", "", "")
  def words(words: String, marks: String, href: String): SelectedPart =
    SelectedPart(piece = true, "", taken = true, Nil, words, marks, href)

  /** The outline the layer writes (records ending 0x1e, their fields 0x1f: "o tag" a node opened, "c" closed, "w words
    * marks link" words, "x tag" a node left out) read back: its top node, None where it has none. */
  def parse(outline: String): Option[SelectedPart] = {
    // the nodes open, innermost first, each with its tag and what it holds so far (newest first)
    var open: List[(String, List[SelectedPart])] = Nil
    var top: Option[SelectedPart] = None
    def add(p: SelectedPart): Unit = open match {
      case (tag, parts) :: rest => open = (tag, p :: parts) :: rest
      case Nil => top = Some(p)
    }
    outline.split('\u001e').foreach { record =>
      val f = record.split("\u001f", -1)
      f(0) match {
        case "o" => open = (f.lift(1).getOrElse(""), Nil) :: open
        case "c" => open match {
          case (tag, parts) :: rest =>
            open = rest
            add(node(tag, taken = true, parts.reverse))
          case Nil => ()
        }
        case "w" => add(words(f.lift(1).getOrElse(""), f.lift(2).getOrElse(""), f.lift(3).getOrElse("")))
        case "x" => add(node(f.lift(1).getOrElse(""), taken = false, Nil))
        case _ => ()
      }
    }
    top
  }
}
