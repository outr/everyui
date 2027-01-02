package everyui.compiler

import org.scalatest.matchers.should.Matchers
import org.scalatest.wordspec.AnyWordSpec

import java.nio.charset.StandardCharsets
import java.nio.file.{Files, Path}
import scala.jdk.CollectionConverters.*
import scala.tasty.inspector.TastyInspector

/** A loop whose condition holds control flow (`while (if (up) at > 0 else at < n)`, `while ({ step(); more })`), which the
  * emitters write as statements ahead of the line that reads it: written ahead of the loop, they were done once and
  * never again, so a very long message made over frames (MarkdownBuild) went on past its last block. They are the first
  * thing in an endless loop instead, done at every turn. */
class LoopConditionSpec extends AnyWordSpec with Matchers {
  private val source =
    """package app {
      |  object Probe {
      |    var at: Int = 0
      |    def more: Boolean = at < 9
      |    def turned(up: Boolean, n: Int): Unit = while (at != 5 && (if (up) at > 0 else at < n)) at += 1
      |    def until(n: Int): Unit = while ({
      |      at += 1
      |      at < n
      |    }) ()
      |    def plain(n: Int): Unit = while (at < n) at += 1
      |  }
      |}
      |""".stripMargin

  /** The program compiled with -Yretain-trees, and emitted for `target`. */
  private def emit(target: String): String = {
    val dir = Files.createTempDirectory("everyui-loop")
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
    "work the condition out again at every turn" in {
      for ((name, test) <- List("Probe_turned" -> "if_v", "Probe_until" -> "")) {
        val lines = body(roku, name)
        val loop = lines.indexOf("whiletrue")
        loop should be >= 0
        val out = lines.indexWhere(_.endsWith("thenexitwhile"))
        out should be > loop
        lines.take(loop).exists(_.startsWith("_v")) shouldBe false
        if (test.nonEmpty) lines.indexWhere(_.startsWith(test)) should be > loop
      }
      swift should include("whiletrue{")
      swift should include("break")
    }
    "write a plain one as before" in {
      body(roku, "Probe_plain").exists(l => l.startsWith("while") && l != "whiletrue") shouldBe true
    }
  }
}
