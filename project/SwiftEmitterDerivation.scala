import java.io.File
import java.nio.charset.StandardCharsets
import java.nio.file.Files
import java.util.regex.Pattern

/** The Swift emitter is the Roku emitter with the syntax swapped: the same lowering decisions, printed as Swift.
  * Rather than a second 2,000-line file that drifts, `SwiftEmitter.scala` is DERIVED at build time from
  * `RokuEmitter.scala` by the replacements in `compiler/swift-derivation.txt` — a source generator on the
  * compiler project. Every replacement must match exactly the number of times the table says, so a change to the
  * Roku emitter that moves a template fails the build instead of leaving a stale twin.
  *
  * The table is a plain record file: `@@ kind` lines start a record (`header-pattern`, `header-replacement`,
  * `old` / `old N`, `new`, `output`); a record's text runs to the next `@@` line, without its trailing newline.
  */
object SwiftEmitterDerivation {
  private def read(f: File): String = new String(Files.readAllBytes(f.toPath), StandardCharsets.UTF_8)

  def parse(table: String): Vector[(String, String)] = {
    val records = Vector.newBuilder[(String, String)]
    var kind: Option[String] = None
    val text = new StringBuilder
    def flush(): Unit = kind.foreach { k => records += k -> text.toString.stripSuffix("\n"); text.clear() }
    table.linesIterator.foreach { line =>
      if (line.startsWith("@@ ")) { flush(); kind = Some(line.drop(3).trim) }
      else if (kind.isDefined) text.append(line).append('\n')
    }
    flush()
    records.result()
  }

  def derive(roku: File, table: File, out: File): File = {
    val records = parse(read(table))
    def one(kind: String): String = records.collectFirst { case (`kind`, t) => t }
      .getOrElse(sys.error(s"swift-derivation: no `$kind` record"))
    var s = read(roku)

    val header = Pattern.compile(one("header-pattern"), Pattern.DOTALL).matcher(s)
    if (!header.find()) sys.error("swift-derivation: the header pattern no longer matches RokuEmitter.scala")
    s = s.substring(0, header.start()) + one("header-replacement") + s.substring(header.end())

    val pairs = records.sliding(2).collect { case Vector((oldKind, o), ("new", n)) if oldKind.startsWith("old") =>
      val count = oldKind.stripPrefix("old").trim
      (o, n, if (count.isEmpty) 1 else count.toInt)
    }.toList
    pairs.zipWithIndex.foreach { case ((o, n, expected), i) =>
      val found = s.split(Pattern.quote(o), -1).length - 1
      if (found != expected)
        sys.error(s"swift-derivation: replacement ${i + 1} expected $expected match(es), found $found:\n  ${o.linesIterator.next().take(100)}")
      s = s.replace(o, n)
    }

    val start = s.indexOf("  // ── output ─────")
    if (start < 0) sys.error("swift-derivation: no output section in RokuEmitter.scala")
    s = s.substring(0, start) + one("output") + "\n"

    out.getParentFile.mkdirs()
    Files.write(out.toPath, s.getBytes(StandardCharsets.UTF_8))
    out
  }

  /** What the Swift runtime (the files in `swift/runtime`) declares that the emitted Swift may name: its functions,
    * types and globals (its top level), but none it keeps private to its file. Written as
    * `everyui.compiler.SwiftRuntimeNames`, which the Swift emitter checks every function its output calls against,
    * so a helper the Roku runtime has and the Swift one lacks fails the emit (as a gap) rather than swiftc on a Mac. */
  def runtimeNames(runtime: Seq[File], out: File): File = {
    val decl = Pattern.compile(
      """(?m)^(?:@\w+(?:\([^)]*\))?[ \t]+)*((?:private|fileprivate)[ \t]+)?(?:static[ \t]+|final[ \t]+)*""" +
        """(?:func|class|struct|enum|let|var|typealias)[ \t]+([A-Za-z_][A-Za-z0-9_]*)""")
    val names = runtime.flatMap { f =>
      val m = decl.matcher(read(f))
      Iterator.continually(m).takeWhile(_.find()).filter(_.group(1) == null).map(_.group(2)).toList
    }.distinct.sorted
    val numbered = Pattern.compile("""(?m)^let rtFixedNames: \[String\] = \[(.*)\]$""")
    val fixed = runtime.map(f => numbered.matcher(read(f))).find(_.find()).map(_.group(1))
      .getOrElse(sys.error("the Swift runtime has no `let rtFixedNames: [String] = [...]` on one line"))
    val lines = names.grouped(8).map(_.map("\"" + _ + "\"").mkString("    ", ", ", ",")).mkString("\n")
    // the names the runtime gives a field or a method of what it makes, and reads of what it is given
    val fields = Pattern.compile("""\[?"([A-Za-z_]\w*)"[\]:]|Name\.n_(\w+)|Names\.id\("(\w+)"\)""")
    val slots = runtime.flatMap { f =>
      val m = fields.matcher(read(f))
      Iterator.continually(m).takeWhile(_.find()).flatMap(x => (1 to 3).map(x.group).filter(_ != null)).toList
    }.distinct.sorted.grouped(8).map(_.map("\"" + _ + "\"").mkString("    ", ", ", ",")).mkString("\n")
    val src = "package everyui.compiler\n\n" +
      "/** Generated from the Swift runtime by project/SwiftEmitterDerivation.scala: what it declares for the\n" +
      "  * emitted Swift to name. */\nobject SwiftRuntimeNames {\n  val all: Set[String] = Set(\n" + lines +
      "\n  )\n  /** The names the runtime numbers itself (rtFixedNames), first in every program's. */\n" +
      s"  val fixed: Seq[String] = Seq($fixed)\n" +
      "  /** The names the runtime gives a field or a method itself, or looks for. */\n  val slots: Set[String] = Set(\n" + slots + "\n  )\n}\n"
    out.getParentFile.mkdirs()
    Files.write(out.toPath, src.getBytes(StandardCharsets.UTF_8))
    out
  }
}
