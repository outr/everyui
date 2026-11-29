import sbt.*
import sbt.io.IO

/** The Qt layer's C ABI (qt/src/main/resources/scala-native/everyui.h) as the backend calls it, generated from the
  * header as the build compiles, so it cannot drift from the C: Scala Native's externs (an `@extern object` in C's own
  * types). What is in Scala's own types (`Abi`, `MediaAbi`, `WebAbi`) is written by hand over these, and the backend
  * calls that.
  *
  * The header is read as it is written: a declaration a line or more, ended by `;`, of `int32_t`, `uint64_t`,
  * `double`, `size_t`, `int16_t`, `uint8_t`, `char` and pointers to them, and `eui_event_fn`, the callback's typedef.
  * Anything else in a declaration fails the build, naming it. The core, everyui-qt-media and everyui-qt-web each take
  * their own of the declarations (a `Binding`'s `takes`), and every declaration is taken by exactly one (`partition`). */
object QtAbi {
  final case class CType(base: String, pointer: Boolean) {
    def isVoid: Boolean = base == "void" && !pointer
  }
  final case class Param(name: String, kind: CType)
  final case class Function(name: String, result: CType, params: List[Param])
  final case class Header(functions: List[Function], callbacks: List[Function])

  private val bases = Set("void", "int32_t", "uint64_t", "double", "size_t", "int16_t", "uint8_t", "char")

  /** The header's declarations, and its callbacks' typedefs. */
  def parse(text: String): Header = {
    val code = text.linesIterator.map(l => l.indexOf("//") match {
      case -1 => l
      case i => l.substring(0, i)
    }).filterNot(_.trim.startsWith("#")).mkString("\n")
      .replaceAll("(?s)extern \"C\" \\{", "").replaceAll("(?s)enum \\w+ \\{.*?\\};", "")
    val statements = code.split(';').map(_.replaceAll("\\s+", " ").trim).filter(_.nonEmpty).filter(_ != "}")
    val typedef = """typedef (.+?) \(\*(\w+)\)\((.*)\)""".r
    val function = """(.+?\W)(eui_\w+) ?\((.*)\)""".r
    val parsed = statements.toList.map {
      case typedef(result, name, params) => Right(Function(name, kind(result, name), parameters(params, name)))
      case function(result, name, params) => Left(Function(name, kind(result, name), parameters(params, name)))
      case other => sys.error(s"QtAbi: everyui.h has a declaration it does not read: $other")
    }
    val callbacks = parsed.collect { case Right(f) => f }
    val known = callbacks.map(_.name).toSet
    val functions = parsed.collect { case Left(f) => f }
    functions.foreach(f => (f.result :: f.params.map(_.kind)).foreach { t =>
      if (!bases(t.base) && !known(t.base)) sys.error(s"QtAbi: ${f.name} has a type it does not bind: ${t.base}")
    })
    Header(functions, callbacks)
  }

  private def kind(written: String, where: String): CType = {
    val w = written.replace("const ", "").trim
    val pointer = w.endsWith("*")
    val base = w.stripSuffix("*").trim
    if (base.contains('*')) sys.error(s"QtAbi: $where has a pointer to a pointer: $written")
    CType(base, pointer)
  }

  private def parameters(written: String, where: String): List[Param] =
    if (written.trim == "void" || written.trim.isEmpty) Nil
    else written.split(',').toList.map { p =>
      val t = p.trim
      val split = math.max(t.lastIndexOf(' '), t.lastIndexOf('*'))
      if (split < 0) sys.error(s"QtAbi: $where has a parameter without a name: $t")
      Param(t.substring(split + 1).trim, kind(t.substring(0, split + 1), where))
    }

  /** The bindings of some of the header's declarations: `name` in `pkg`, the declarations `takes` picks; `blocking`
    * the calls the collector is not to wait for (the thread is in the library's loop). */
  final case class Binding(pkg: String, name: String, takes: String => Boolean,
                           blocking: Set[String] = Set.empty, about: String)

  /** Media's declarations (everyui_qt_media.cpp) and the web guests' (everyui_qt_web.cpp); the core has the rest. */
  def media(name: String): Boolean = name == "eui_media_install" || name.startsWith("eui_audio_")
  def web(name: String): Boolean = name.startsWith("eui_web_")
  def core(name: String): Boolean = !media(name) && !web(name)

  /** The header's declarations each binding takes, failing where one is taken by none or by more than one. */
  def partition(header: Header, bindings: Seq[Binding]): Map[Binding, List[Function]] = {
    header.functions.foreach { f =>
      val by = bindings.filter(_.takes(f.name))
      if (by.size != 1) sys.error(s"QtAbi: ${f.name} is bound by ${by.size} of ${bindings.map(_.name).mkString(", ")}")
    }
    bindings.map(b => b -> header.functions.filter(f => b.takes(f.name))).toMap
  }

  // --- Scala Native ---------------------------------------------------------------------------------------------------

  private def native(t: CType): String = t match {
    case CType("char", true) => "CString"
    case CType("uint8_t", true) => "Ptr[Byte]"
    case CType(b, true) => "Ptr[" + native(CType(b, false)) + "]"
    case CType("void", false) => "Unit"
    case CType("int32_t", false) => "CInt"
    case CType("uint64_t", false) => "Long"
    case CType("double", false) => "CDouble"
    case CType("size_t", false) => "CSize"
    case CType("int16_t", false) => "CShort"
    case CType("uint8_t", false) => "Byte"
    case CType(callback, false) => callback
  }

  /** Scala Native's externs for `functions`, with the header's callbacks as function pointer types. */
  def scalaNative(b: Binding, functions: List[Function], header: Header): String = {
    val callbacks = header.callbacks.filter(c => functions.exists(f => f.params.exists(_.kind.base == c.name)))
    val types = callbacks.map(c => "  type " + c.name + " = CFuncPtr" + c.params.size + "[" +
      (c.params.map(p => native(p.kind)) :+ native(c.result)).mkString(", ") + "]\n").mkString
    val defs = functions.map { f =>
      "  " + (if (b.blocking(f.name)) "@blocking " else "") + "def " + f.name + "(" +
        f.params.map(p => p.name + ": " + native(p.kind)).mkString(", ") + "): " + native(f.result) + " = extern\n"
    }.mkString
    s"""package ${b.pkg}
       |
       |import scala.scalanative.unsafe.*
       |
       |/** ${b.about}: Scala Native's externs, in C's own types.
       |  * Generated from everyui.h by the build (project/QtAbi.scala). */
       |@extern object ${b.name} {
       |$types$defs}
       |""".stripMargin
  }

  // --- the build ------------------------------------------------------------------------------------------------------

  /** The header, from the build's root. */
  def header(root: File): Header = parse(IO.read(root / "qt" / "src" / "main" / "resources" / "scala-native" / "everyui.h"))

  /** The core's, everyui-qt-media's and everyui-qt-web's bindings. */
  val coreBinding = Binding("everyui.qt", "Lib", core, Set("eui_run"),
    "The render library's C ABI (everyui.h), drawn by everyui_qt.cpp")
  val mediaBinding = Binding("everyui.render", "MediaLib", media, Set.empty,
    "everyui-qt-media's part of the Qt layer's C ABI (everyui.h; everyui_qt_media.cpp): players and voice audio")
  val webBinding = Binding("everyui.render", "WebLib", web, Set.empty,
    "The web guests' part of the Qt layer's C ABI (everyui.h; everyui_qt_web.cpp), over Qt WebEngine")
  val bindings: Seq[Binding] = Seq(coreBinding, mediaBinding, webBinding)

  private def written(file: File, text: String): File = {
    if (!file.isFile || IO.read(file) != text) IO.write(file, text)
    file
  }

  /** `binding`'s Scala Native externs, under `out`. */
  def nativeSources(root: File, binding: Binding, out: File): Seq[File] = {
    val h = header(root)
    val functions = partition(h, bindings)(binding)
    Seq(written(out / binding.pkg.replace('.', '/') / (binding.name + ".scala"), scalaNative(binding, functions, h)))
  }

}
