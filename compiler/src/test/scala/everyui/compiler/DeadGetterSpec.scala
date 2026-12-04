package everyui.compiler

import org.scalatest.BeforeAndAfterAll
import org.scalatest.matchers.should.Matchers
import org.scalatest.wordspec.AnyWordSpec

import java.nio.charset.StandardCharsets
import java.nio.file.{Files, Path}
import scala.jdk.CollectionConverters.*
import scala.tasty.inspector.TastyInspector

/** A paren-less getter read on an instance of a class nothing in the program constructs is dead at runtime, as a call
  * with arguments into one is (RtDead): its function is not emitted, so a direct call to it named a function neither
  * output defines. NaboTV's Apple build on 0.1.81: a Container's `handOffs.travelled`, read only where a container was
  * given hand-offs of its own, which NaboTV never does ("the Swift runtime has no `HandOffs_travelled`"). Here `Helper`
  * is made only by a method the program's `@main` never reaches (a Container's hand-offs), its getter read behind a
  * null check. Pruning runs only from an `@main`. */
class DeadGetterSpec extends AnyWordSpec with Matchers with BeforeAndAfterAll {
  private val dir = Files.createTempDirectory("everyui-dead-getter")

  override def afterAll(): Unit =
    Files.walk(dir).iterator().asScala.toList.reverse.foreach(Files.delete)

  private val classpath =
    (List(classOf[scala.Option[?]], classOf[scala.deriving.Mirror]).map(c =>
      Path.of(c.getProtectionDomain.getCodeSource.getLocation.toURI).toString) :+ System.getProperty("java.class.path"))
      .mkString(java.io.File.pathSeparator)

  private val source =
    """package deadgetter
      |
      |final class Helper(owner: Holder) {
      |  def value: Int = 42
      |}
      |
      |class Holder {
      |  var helper: Helper = null
      |  def made(): Helper = { helper = new Helper(this); helper }
      |  def read: Int = if (helper == null) 0 else helper.value
      |}
      |
      |@main def deadGetter(): Unit = println(new Holder().read)
      |""".stripMargin

  private lazy val classes: Path = {
    val src = Files.createDirectories(dir.resolve("src"))
    val file = Files.write(src.resolve("DeadGetter.scala"), source.getBytes(StandardCharsets.UTF_8)).toString
    val out = Files.createDirectories(dir.resolve("classes"))
    dotty.tools.dotc.Main.process(Array("-d", out.toString, "-Yretain-trees", "-classpath", classpath, file))
      .hasErrors shouldBe false
    out
  }

  private def emit(target: String): (Emitter, String) = {
    val out = dir.resolve(s"out-$target")
    val emitter: Emitter =
      if (target == "swift") new SwiftEmitter(out, None, "deadgetter") else new RokuEmitter(out, None, "deadgetter")
    val tasty = Files.walk(classes).iterator().asScala.map(_.toString).filter(_.endsWith(".tasty")).toList.sorted
    TastyInspector.inspectAllTastyFiles(tasty, Nil, classpath.split(java.io.File.pathSeparator).toList)(emitter) shouldBe
      true
    emitter.writeOutput()
    val code = Files.walk(out).iterator().asScala.filter(Files.isRegularFile(_))
      .map(p => new String(Files.readAllBytes(p), StandardCharsets.UTF_8)).mkString("\n")
    (emitter, code)
  }

  "A paren-less getter of a class nothing constructs" should {
    "be dead where it is read in the Swift, with no call to a function never emitted" in {
      val (emitter, code) = emit("swift")
      emitter.unsupported shouldBe Nil
      code should include("RtDead(")
      code should not include "Helper_value("
    }
    "be dead where it is read in the BrightScript too" in {
      val (emitter, code) = emit("roku")
      emitter.unsupported shouldBe Nil
      code should include("RtDead(")
      code should not include "Helper_value("
    }
  }
}
