package everyui.compiler

import org.scalatest.matchers.should.Matchers
import org.scalatest.wordspec.AnyWordSpec

import java.nio.charset.StandardCharsets
import java.nio.file.{Files, Path}
import scala.jdk.CollectionConverters.*
import scala.tasty.inspector.TastyInspector

/** `a && b` and `a || b` whose right side holds control flow (a match, an if, a block), which the emitters write as
  * statements ahead of the line that reads it: those statements ran whatever `a` was, so `m.nonEmpty && (find(m) match
  * { case Some(c) => c.run(); true; case None => false })` ran the command found for an empty `m`, which on a Roku was
  * every keymap command on every key (Keymap.tap). They now run under an `if` on `a`. */
class ShortCircuitSpec extends AnyWordSpec with Matchers {
  private val source =
    """package app {
      |  object Probe {
      |    var ran: Int = 0
      |    def find(m: String): Option[String] = if (m == "x") Some(m) else None
      |    def both(m: String): Boolean = m.nonEmpty && (find(m) match {
      |      case Some(_) =>
      |        ran += 1
      |        true
      |      case None => false
      |    })
      |    def either(m: String): Boolean = m.isEmpty || (find(m) match {
      |      case Some(_) =>
      |        ran += 10
      |        true
      |      case None => false
      |    })
      |    def plain(a: Boolean, b: Boolean): Boolean = a && b
      |  }
      |}
      |""".stripMargin

  /** The program compiled with -Yretain-trees, and emitted for `target`. */
  private def emit(target: String): String = {
    val dir = Files.createTempDirectory("everyui-shortcircuit")
    val src = dir.resolve("Probe.scala")
    Files.write(src, source.getBytes(StandardCharsets.UTF_8))
    val classes = Files.createDirectories(dir.resolve("classes"))
    val cp = (List(classOf[scala.Option[?]], classOf[scala.deriving.Mirror]).map(c =>
      Path.of(c.getProtectionDomain.getCodeSource.getLocation.toURI).toString) :+ System.getProperty("java.class.path"))
      .mkString(java.io.File.pathSeparator)
    val reporter = dotty.tools.dotc.Main.process(Array("-d", classes.toString, "-Yretain-trees", "-classpath", cp,
      src.toString))
    reporter.hasErrors shouldBe false
    val tasty = Files.walk(classes).iterator().asScala.map(_.toString).filter(_.endsWith(".tasty")).toList.sorted
    val out = dir.resolve("out")
    val emitter: Emitter =
      if (target == "swift") new SwiftEmitter(out, None, "probe") else new RokuEmitter(out, None, "probe")
    TastyInspector.inspectAllTastyFiles(tasty, Nil, cp.split(java.io.File.pathSeparator).toList)(emitter) shouldBe true
    emitter.writeOutput()
    val written = Files.walk(out).iterator().asScala.filter(p => p.toString.endsWith(".brs") ||
      p.toString.endsWith(".swift")).toList.sorted
    written.map((p: Path) => new String(Files.readAllBytes(p), StandardCharsets.UTF_8)).mkString("\n").linesIterator
      .map(_.replace(" ", "")).filterNot(l => l.startsWith("'") || l.startsWith("//")).mkString("\n")
  }

  private lazy val roku = emit("roku")
  private lazy val swift = emit("swift")

  // the lines of the function `name` emitted
  private def body(code: String, name: String): List[String] =
    code.linesIterator.dropWhile(l => !l.contains(name + "(")).drop(1).takeWhile(l => !l.startsWith("endfunction") &&
      !l.startsWith("}")).toList

  "The Roku and Swift emitters" should {
    "read a right side that holds a match only where the left leaves it to be read" in {
      val both = body(roku, "Probe_both")
      val guard = both.indexWhere(_.startsWith("if_v"))
      guard should be >= 0
      both.indexWhere(_.contains("Probe_find(")) should be > guard
      val either = body(roku, "Probe_either")
      val notGuard = either.indexWhere(_.startsWith("ifnot_v"))
      notGuard should be >= 0
      either.indexWhere(_.contains("Probe_find(")) should be > notGuard
      swift should include("if(try_v")
      swift should include("if!(try_v")
    }
    "write a plain one inline as before" in {
      roku should include("return(aandb)")
    }
  }
}
