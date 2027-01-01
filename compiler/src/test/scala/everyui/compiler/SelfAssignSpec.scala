package everyui.compiler

import org.scalatest.matchers.should.Matchers
import org.scalatest.wordspec.AnyWordSpec

import java.nio.charset.StandardCharsets
import java.nio.file.{Files, Path}
import scala.jdk.CollectionConverters.*
import scala.tasty.inspector.TastyInspector

/** A case's binding sunk into a local of its own name, as ChatRow.hear has it (`val m = item match { case Some(m:
  * Message) => Some(m) ... }`, the Some erased): the Swift emitter wrote `m = try m`, which swiftc refuses ("assigning
  * a variable to itself"), so the example's tvOS app did not compile. It now writes nothing there; the binding is still
  * taken from the scrutinee. */
class SelfAssignSpec extends AnyWordSpec with Matchers {
  private val source =
    """package app {
      |  class Message(val text: String)
      |  object Probe {
      |    def run(item: Option[Any]): String = {
      |      val m = item match {
      |        case Some(m: Message) => Some(m)
      |        case _ => None
      |      }
      |      m.map(_.text).getOrElse("")
      |    }
      |  }
      |}
      |""".stripMargin

  /** The program compiled with -Yretain-trees and emitted as Swift: its lines, spaces taken out. */
  private lazy val swift: List[String] = {
    val dir = Files.createTempDirectory("everyui-selfassign")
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
    val emitter = new SwiftEmitter(out, None, "probe")
    TastyInspector.inspectAllTastyFiles(tasty, Nil, cp.split(java.io.File.pathSeparator).toList)(emitter) shouldBe true
    emitter.writeOutput()
    Files.walk(out).iterator().asScala.filter(_.toString.endsWith(".swift")).toList.sorted
      .map((p: Path) => new String(Files.readAllBytes(p), StandardCharsets.UTF_8)).mkString("\n").linesIterator
      .map(_.replace(" ", "")).toList
  }

  private val assign = """^([A-Za-z_][A-Za-z0-9_]*)=(?:try)?(.*)$""".r

  "The Swift emitter" should {
    "never assign a local to itself" in {
      val selves = swift.collect { case l @ assign(lhs, rhs) if rhs == lhs => l }
      selves shouldBe Nil
    }
    "still bind the case's local from the scrutinee" in {
      swift.exists(l => l.startsWith("m=_mt") || l.startsWith("m=try_mt")) shouldBe true
    }
  }
}
