import sbt.*
import sbt.io.IO

/** The Qt layer's C ABI (qt/src/main/resources/scala-native/everyui.h) as each edition of the backend calls it,
  * generated from the header as the build compiles, so neither can drift from the C: Scala Native's externs (an
  * `@extern object` in C's own types) and the JVM's bindings over the Foreign Function and Memory API (a Java class
  * of downcall handles, with the one callback's upcall), and the JVM's native-image metadata for them. What is in Scala's
  * own types (`Abi`, `MediaAbi`, `PdfAbi`, `WebAbi`) is written by hand over these, an edition each, and the backend
  * calls that.
  *
  * The header is read as it is written: a declaration a line or more, ended by `;`, of `int32_t`, `uint64_t`,
  * `double`, `size_t`, `int16_t`, `uint8_t`, `char` and pointers to them, and `eui_event_fn`, the callback's typedef.
  * Anything else in a declaration fails the build, naming it. The core, everyui-qt-media (its players and, a library
  * apart, its PDFs) and everyui-qt-web each take their own of the declarations (a `Binding`'s `takes`), and every
  * declaration is taken by exactly one (`partition`). */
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

  /** One edition's bindings of some of the header's declarations: `name` in `pkg`, of `library` (its file
    * lib<library>.so on the JVM), the declarations `takes` picks; on Scala Native, `blocking` the calls the collector
    * is not to wait for (the thread is in the library's loop); `found` the class of the module's that the backend
    * makes by its name (`Os.made`), which a native image must be told of. */
  final case class Binding(pkg: String, name: String, library: String, takes: String => Boolean,
                           blocking: Set[String] = Set.empty, about: String, found: Option[String] = None)

  /** Media's declarations (everyui_qt_media.cpp), the PDFs' (everyui_qt_pdf.cpp) and the web guests'
    * (everyui_qt_web.cpp); the core has the rest. */
  def media(name: String): Boolean = name == "eui_media_install" || name == "eui_media_plays" ||
    name.startsWith("eui_audio_")
  def pdf(name: String): Boolean = name.startsWith("eui_pdf_")
  def web(name: String): Boolean = name.startsWith("eui_web_")
  def core(name: String): Boolean = !media(name) && !pdf(name) && !web(name)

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

  // --- the JVM, over FFM ----------------------------------------------------------------------------------------------

  private def java(t: CType): String = t match {
    case CType(_, true) => "MemorySegment"
    case CType("void", false) => "void"
    case CType("int32_t", false) => "int"
    case CType("uint64_t" | "size_t", false) => "long"
    case CType("double", false) => "double"
    case CType("int16_t", false) => "short"
    case CType("uint8_t", false) => "byte"
    case CType(_, false) => "MemorySegment"
  }

  private def layout(t: CType): String = t match {
    case CType(_, true) => "ADDRESS"
    case CType("int32_t", false) => "JAVA_INT"
    case CType("uint64_t" | "size_t", false) => "JAVA_LONG"
    case CType("double", false) => "JAVA_DOUBLE"
    case CType("int16_t", false) => "JAVA_SHORT"
    case CType("uint8_t", false) => "JAVA_BYTE"
    case CType(_, false) => "ADDRESS"
  }

  private def descriptor(f: Function): String = {
    val args = f.params.map(p => layout(p.kind))
    if (f.result.isVoid) "FunctionDescriptor.ofVoid(" + args.mkString(", ") + ")"
    else "FunctionDescriptor.of(" + (layout(f.result) :: args).mkString(", ") + ")"
  }

  private def boxed(t: String): String = t match {
    case "int" => "int.class"
    case "long" => "long.class"
    case "double" => "double.class"
    case "short" => "short.class"
    case "byte" => "byte.class"
    case _ => "MemorySegment.class"
  }

  /** The JVM's bindings for `functions`: each function's address, found in the library as the class is first used, and
    * its downcall handle, an unbound one (the address its first argument) in a nested `Down` made without the library,
    * so a native image makes the handles as it builds (`Down` initialized at build time) and calls them directly; a
    * static method each, in C's own types (pointers as MemorySegments); and each callback as an interface, with the one
    * upcall stub that calls the target given it, catching whatever it throws (nothing may cross back into C). */
  def jvm(b: Binding, functions: List[Function], header: Header): String = {
    val callbacks = header.callbacks.filter(c => functions.exists(f => f.params.exists(_.kind.base == c.name)))
    val addresses = functions.map(f => "  private static final MemorySegment " + f.name + " = QtLibrary.find(LIBRARY, \"" +
      f.name + "\");\n").mkString
    val handles = functions.map(f => "    static final MethodHandle " + f.name + " = LINKER.downcallHandle(" +
      descriptor(f) + ");\n").mkString
    val calls = functions.map { f =>
      val params = f.params.map(p => java(p.kind) + " " + p.name).mkString(", ")
      val args = (f.name :: f.params.map(_.name)).mkString(", ")
      val call = "Down." + f.name + ".invokeExact(" + args + ")"
      val body = if (f.result.isVoid) call + ";" else "return (" + java(f.result) + ") " + call + ";"
      "  public static " + java(f.result) + " " + f.name + "(" + params + ") {\n" +
        "    try { " + body + " } catch (Throwable t) { throw QtLibrary.failed(t); }\n  }\n"
    }.mkString
    val upcalls = callbacks.map { c =>
      val params = c.params.map(p => java(p.kind) + " " + p.name).mkString(", ")
      val names = c.params.map(_.name).mkString(", ")
      val result = java(c.result)
      s"""
         |  /** The callback ${c.name}: what the library calls, on the thread that called it. */
         |  public interface ${c.name} {
         |    $result call($params);
         |  }
         |
         |  private static volatile ${c.name} ${c.name}Target;
         |
         |  private static $result ${c.name}Upcall($params) {
         |    try { return ${c.name}Target.call($names); }
         |    catch (Throwable t) { QtLibrary.uncaught(t); return 0; }
         |  }
         |
         |  private static MemorySegment ${c.name}Stub;
         |
         |  /** The one stub for ${c.name}, calling `target` from now on. */
         |  public static synchronized MemorySegment ${c.name}(${c.name} target) {
         |    ${c.name}Target = target;
         |    if (${c.name}Stub == null) {
         |      try {
         |        MethodHandle up = MethodHandles.lookup().findStatic(${b.name}.class, "${c.name}Upcall",
         |          MethodType.methodType(${boxed(result)}${c.params.map(p => ", " + boxed(java(p.kind))).mkString}));
         |        ${c.name}Stub = Linker.nativeLinker().upcallStub(up, ${descriptor(c)}, Arena.global());
         |      } catch (ReflectiveOperationException e) {
         |        throw new IllegalStateException(e);
         |      }
         |    }
         |    return ${c.name}Stub;
         |  }
         |""".stripMargin
    }.mkString
    s"""package ${b.pkg};
       |
       |import java.lang.foreign.Arena;
       |import java.lang.foreign.FunctionDescriptor;
       |import java.lang.foreign.Linker;
       |import java.lang.foreign.MemorySegment;
       |import java.lang.foreign.SymbolLookup;
       |import java.lang.invoke.MethodHandle;
       |import java.lang.invoke.MethodHandles;
       |import java.lang.invoke.MethodType;
       |
       |import everyui.qt.QtLibrary;
       |
       |import static java.lang.foreign.ValueLayout.*;
       |
       |/** ${b.about}: the JVM's bindings over FFM, in C's own types.
       | * Generated from everyui.h by the build (project/QtAbi.scala). */
       |public final class ${b.name} {
       |  private ${b.name}() {}
       |
       |  private static final SymbolLookup LIBRARY = QtLibrary.lookup("${b.library}");
       |$addresses
       |  /** The downcall handles, unbound: made without the library, so a native image makes them as it builds. */
       |  static final class Down {
       |    private Down() {}
       |    private static final Linker LINKER = Linker.nativeLinker();
       |$handles  }
       |
       |$calls$upcalls}
       |""".stripMargin
  }

  private def nativeImageType(t: CType): String = t match {
    case CType(_, true) => "void*"
    case CType("void", false) => "void"
    case CType("int32_t", false) => "jint"
    case CType("uint64_t" | "size_t", false) => "jlong"
    case CType("double", false) => "jdouble"
    case CType("int16_t", false) => "jshort"
    case CType("uint8_t", false) => "jbyte"
    case CType(_, false) => "void*"
  }

  private def quoted(s: String): String = "\"" + s + "\""

  /** native-image's reachability metadata for the JVM's bindings: each downcall's shape, the callbacks' upcalls (direct
    * ones, to their static methods), and those methods found by reflection. */
  def nativeImage(b: Binding, functions: List[Function], header: Header): String = {
    val callbacks = header.callbacks.filter(c => functions.exists(f => f.params.exists(_.kind.base == c.name)))
    def shape(f: Function): String = "\"returnType\": " + quoted(nativeImageType(f.result)) + ", \"parameterTypes\": [" +
      f.params.map(p => quoted(nativeImageType(p.kind))).mkString(", ") + "]"
    val downcalls = functions.map(shape).distinct.map("      { " + _ + " }").mkString(",\n")
    val upcalls = callbacks.map(c => "      { \"class\": " + quoted(b.pkg + "." + b.name) + ", \"method\": " +
      quoted(c.name + "Upcall") + ", " + shape(c) + " }").mkString(",\n")
    val made = b.found.toList.map(c => "    { \"type\": " + quoted(c) + ", \"methods\": [{ \"name\": \"<init>\", \"parameterTypes\": [] }] }")
    val reflection = (made ++ callbacks.map(c => "    { \"type\": " + quoted(b.pkg + "." + b.name) + ", \"methods\": [{ \"name\": " +
      quoted(c.name + "Upcall") + ", \"parameterTypes\": [" + c.params.map(p => quoted(java(p.kind) match {
        case "MemorySegment" => "java.lang.foreign.MemorySegment"
        case other => other
      })).mkString(", ") + "] }] }")).mkString(",\n")
    s"""{
       |  "foreign": {
       |    "downcalls": [
       |$downcalls
       |    ],
       |    "directUpcalls": [
       |$upcalls
       |    ]
       |  },
       |  "reflection": [
       |$reflection
       |  ]
       |}
       |""".stripMargin
  }

  // --- the build ------------------------------------------------------------------------------------------------------

  /** The header, from the build's root. */
  def header(root: File): Header = parse(IO.read(root / "qt" / "src" / "main" / "resources" / "scala-native" / "everyui.h"))

  /** The core's, everyui-qt-media's (its players', and its PDFs' in a library of their own, so a machine without Qt
    * PDF loads the players) and everyui-qt-web's bindings, the Scala Native names and the JVM's the same. */
  val coreBinding = Binding("everyui.qt", "Lib", "everyui_qt", core, Set("eui_run"),
    "The render library's C ABI (everyui.h), drawn by everyui_qt.cpp")
  val mediaBinding = Binding("everyui.render", "MediaLib", "everyui_qt_media", media, Set.empty,
    "everyui-qt-media's part of the Qt layer's C ABI (everyui.h; everyui_qt_media.cpp): players and voice audio",
    Some("everyui.render.QtMultimedia"))
  val pdfBinding = Binding("everyui.render", "PdfLib", "everyui_qt_pdf", pdf, Set.empty,
    "everyui-qt-media's PDFs in the Qt layer's C ABI (everyui.h; everyui_qt_pdf.cpp, over Qt PDF), a library apart",
    Some("everyui.render.QtPdfDocs"))
  val webBinding = Binding("everyui.render", "WebLib", "everyui_qt_web", web, Set.empty,
    "The web guests' part of the Qt layer's C ABI (everyui.h; everyui_qt_web.cpp), over Qt WebEngine",
    Some("everyui.render.QtWebGuests"))
  val bindings: Seq[Binding] = Seq(coreBinding, mediaBinding, pdfBinding, webBinding)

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

  /** `binding`'s JVM bindings, under `out`. */
  def jvmSources(root: File, binding: Binding, out: File): Seq[File] = {
    val h = header(root)
    val functions = partition(h, bindings)(binding)
    Seq(written(out / binding.pkg.replace('.', '/') / (binding.name + ".java"), jvm(binding, functions, h)))
  }

  /** `binding`'s native-image metadata, as a resource under `resources` at native-image's place for `artifact`: what
    * the build writes (`write`) and checks the committed files against (`check`). */
  def nativeImageFiles(root: File, binding: Binding, artifact: String, resources: File): Seq[(File, String)] = {
    val h = header(root)
    val functions = partition(h, bindings)(binding)
    val dir = resources / "META-INF" / "native-image" / "com.outr" / artifact
    Seq(
      dir / "reachability-metadata.json" -> nativeImage(binding, functions, h),
      dir / "native-image.properties" -> ("Args = --enable-native-access=ALL-UNNAMED --initialize-at-build-time=" +
        binding.pkg + "." + binding.name + "$Down\n"))
  }

  def write(files: Seq[(File, String)]): Seq[File] = files.map { case (f, text) => written(f, text) }

  /** The files that are not as the header makes them, by their paths. */
  def stale(files: Seq[(File, String)]): Seq[File] =
    files.collect { case (f, text) if !f.isFile || IO.read(f) != text => f }

  /** The names `binding` takes, for checking a built library's exports against. */
  def names(root: File, binding: Binding): Set[String] = partition(header(root), bindings)(binding).map(_.name).toSet
}
