package everyui.compiler

import org.scalatest.matchers.should.Matchers
import org.scalatest.wordspec.AnyWordSpec

import java.nio.charset.StandardCharsets
import java.nio.file.{Files, Path}
import scala.jdk.CollectionConverters.*
import scala.tasty.inspector.TastyInspector

/** A val of a library module (`Double.NegativeInfinity`) was written as a member of the module, `Double_.NegativeInfinity`:
  * `Double_` is nothing on a Roku, `invalid`, and the `.` on it stopped the channel (ProbeShelf's and TextProbes'
  * `Double.NegativeInfinity` took the chat and Markdown demos down in brs-engine), and no strict build said so, the gap
  * check knowing only methods. An infinity is now the largest number the target holds, with its sign, on a Roku (it
  * cannot write one down) and itself in Swift, and a NaN the runtime's own number for it on a Roku (RtNaN, found by
  * isNaN); any other such val is a gap a strict build names. */
class LibraryValSpec extends AnyWordSpec with Matchers {
  private val source =
    """package app {
      |  object Probe {
      |    var low: Double = Double.NegativeInfinity
      |    def high: Double = Double.PositiveInfinity
      |    def floatHigh: Float = Float.PositiveInfinity
      |    def notANumber: Double = Double.NaN
      |    def most: Double = Double.MaxValue
      |    def tiny: Double = Double.MinPositiveValue
      |    def gap(x: Double): Boolean = x.isNaN
      |  }
      |}
      |""".stripMargin

  /** The program compiled with -Yretain-trees, and emitted for `target`: what it wrote, and its gaps. */
  private def emit(target: String): (String, List[String]) = {
    val dir = Files.createTempDirectory("everyui-libraryval")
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
    (written.map((p: Path) => new String(Files.readAllBytes(p), StandardCharsets.UTF_8)).mkString("\n").linesIterator
      .map(_.replace(" ", "")).filterNot(l => l.startsWith("'") || l.startsWith("//")).mkString("\n"), emitter.unsupported)
  }

  private lazy val (roku, rokuGaps) = emit("roku")
  private lazy val (swift, swiftGaps) = emit("swift")

  // the lines of the function `name` emitted
  private def body(code: String, name: String): String =
    code.linesIterator.dropWhile(l => !l.contains(name + "(")).drop(1).takeWhile(l => !l.startsWith("endfunction") &&
      !l.startsWith("}")).mkString("\n")

  "The Roku and Swift emitters" should {
    "write an infinity as the largest number a Roku holds, with its sign" in {
      roku should not include "Double_."
      roku should not include "Float_."
      roku should include("=RtDoubleMin()")
      body(roku, "Probe_high") should include("RtDoubleMax()")
      body(roku, "Probe_floatHigh") should include("RtDoubleMax()")
      body(roku, "Probe_most") should include("RtDoubleMax()")
    }
    "write an infinity as itself in Swift" in {
      swift should include("V.vDbl(-Double.infinity)")
      body(swift, "Probe_high") should include("V.vDbl(Double.infinity)")
      body(swift, "Probe_floatHigh") should include("V.vDbl(Double.infinity)")
    }
    "write a NaN as the runtime's own number for it on a Roku, and itself in Swift, and find it by isNaN" in {
      body(roku, "Probe_notANumber") should include("RtNaN()")
      body(roku, "Probe_gap") should include("_isNaN(")
      body(swift, "Probe_notANumber") should include("V.vDbl(Double.nan)")
      body(swift, "Probe_gap") should include("_isNaN(")
    }
    "name any other val of a library module as a gap" in {
      rokuGaps.mkString("\n") should include("MinPositiveValue on scala.Double")
      swiftGaps.mkString("\n") should include("MinPositiveValue on scala.Double")
      rokuGaps.filterNot(_.contains("MinPositiveValue")) shouldBe Nil
      swiftGaps.filterNot(_.contains("MinPositiveValue")) shouldBe Nil
    }
  }
}
