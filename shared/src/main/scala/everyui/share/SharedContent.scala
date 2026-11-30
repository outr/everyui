package everyui.share

import everyui.file.PickedFile

/** What the person shared with the app from another (`ShareTarget.received`): a title, words and a link, each None
  * where none came (a browser often sends a shared link as the text), and files, as a pick hands them
  * (`PickedFile`: its name, size, type and bytes). */
case class SharedContent(title: Option[String], text: Option[String], url: Option[String], files: List[PickedFile]) {
  /** Whether nothing came: no words, no link and no files. */
  def isEmpty: Boolean = title.isEmpty && text.isEmpty && url.isEmpty && files.isEmpty
}
