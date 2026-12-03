package everyui.sbt

import java.io.File

/** What a part of the Qt layer may not need directly (its ELF DT_NEEDED, read by `Elf`): the libraries of the parts
  * it opens by name instead, so a machine without them runs the rest. The core's library and a Scala Native binary
  * need no Qt WebEngine and no Qt PDF (their parts are libraries apart, opened as the first guest or PdfView needs
  * them); everyui-qt-media's library needs no Qt PDF (libeveryui_qt_pdf.so has it), so a machine without Qt PDF still
  * plays its videos and sounds. QtNatives checks each library it builds, and EveryUIQtPlugin each binary it links. */
object QtNeeded {
  /** The libraries' names (their sonames' beginnings) a part opens by name rather than needing them. */
  val webEngine: Seq[String] = Seq("libQt6WebEngine")
  val pdf: Seq[String] = Seq("libQt6Pdf")
  val multimedia: Seq[String] = Seq("libQt6Multimedia")

  /** What each of the layer's libraries (by its name, lib<name>.so) may not need. */
  def forbidden(library: String): Seq[String] = library match {
    case "everyui_qt" => webEngine ++ pdf ++ multimedia
    case "everyui_qt_media" => webEngine ++ pdf
    case "everyui_qt_pdf" => webEngine ++ multimedia
    case "everyui_qt_web" => pdf ++ multimedia
    case _ => Nil
  }

  /** What a Scala Native binary may not need: Qt WebEngine and Qt PDF (their libraries are embedded and opened). */
  val binary: Seq[String] = webEngine ++ pdf

  /** The libraries `file` needs that begin with one of `names`: none where it is no ELF file. */
  def needs(file: File, names: Seq[String]): Seq[String] =
    Elf.dynamic(file).toSeq.flatMap(_.needed).filter(n => names.exists(n.startsWith))

  /** Fails, naming them, where `file` needs any of `names` (`what` says what it is, and why not). */
  def check(file: File, names: Seq[String], what: String): Unit = {
    val wrong = needs(file, names)
    if (wrong.nonEmpty) throw new IllegalStateException(what + " (" + file.getName + ") needs " + wrong.mkString(", ") +
      " directly, which it must open by name instead: a machine without it would not load the rest")
  }
}
