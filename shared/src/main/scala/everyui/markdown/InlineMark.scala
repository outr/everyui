package everyui.markdown

/** Where a paragraph's words were last parsed up to a settled line end (`Inlines.resume`): the source they were in, how
  * far into it the settled part goes, the pieces it made, and the references it was parsed with. Words that go on from
  * the same start are parsed only from there. */
private[markdown] final class InlineMark(val source: String, val at: Int, val pieces: List[MdInline],
                                         val refs: Map[String, MdReference])

private[markdown] object InlineMark {
  /** Nothing parsed yet. */
  val none: InlineMark = new InlineMark("", 0, Nil, Map.empty)
}
