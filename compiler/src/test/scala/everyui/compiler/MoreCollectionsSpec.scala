package everyui.compiler

import org.scalatest.BeforeAndAfterAll
import org.scalatest.matchers.should.Matchers
import org.scalatest.wordspec.AnyWordSpec

import java.nio.charset.StandardCharsets
import java.nio.file.{Files, Path}
import scala.jdk.CollectionConverters.*
import scala.tasty.inspector.TastyInspector

/** What of Scala's library is written for Apple alone (reactifytest.MoreCollections runs the rest on every target): a
  * Some of None apart from None, a regular expression's groups in a pattern, a ClassTag's pattern, a hash. And what was
  * wrong of the emitter's own, each a call to a function nothing defined: a class's companion named as a value, what a
  * second constructor calls, an object in a class. */
class MoreCollectionsSpec extends AnyWordSpec with Matchers with BeforeAndAfterAll {
  private val dir = Files.createTempDirectory("everyui-more-collections")

  override def afterAll(): Unit =
    Files.walk(dir).iterator().asScala.toList.reverse.foreach(Files.delete)

  private val classpath =
    (List(classOf[scala.Option[?]], classOf[scala.deriving.Mirror]).map(c =>
      Path.of(c.getProtectionDomain.getCodeSource.getLocation.toURI).toString) :+ System.getProperty("java.class.path"))
      .mkString(java.io.File.pathSeparator)

  private val nested =
    """package more
      |
      |object Nested {
      |  def choice(s: String): Option[Option[Int]] = if (s.isEmpty) Some(None) else None
      |  def said(o: Option[Option[Int]]): String = o match {
      |    case Some(None) => "none"
      |    case Some(Some(n)) => n.toString
      |    case None => "-"
      |  }
      |  def flat(o: Option[Option[Int]]): Option[Int] = o.flatten
      |}
      |
      |@main def nestedMain(): Unit = println(Nested.said(Nested.choice("")) + Nested.flat(Nested.choice("a")).isEmpty.toString)
      |""".stripMargin

  private val apple =
    """package more
      |
      |import scala.reflect.ClassTag
      |
      |object Names {
      |  final case class Preset(name: String, dark: Boolean = false)
      |  val Day = "([0-9]+)-([0-9]+)".r
      |}
      |
      |object Kept {
      |  val Preset: Names.Preset.type = Names.Preset
      |  def made: Names.Preset = Preset("a", true)
      |}
      |
      |final class Reader(text: String) {
      |  object Codes { val First = 1 }
      |  def this(n: Int) = this(Reader.asText(n))
      |  def read: String = text + Codes.First.toString
      |}
      |object Reader {
      |  def asText(n: Int): String = "n" + n.toString
      |}
      |
      |object Asked {
      |  def only[T](x: Any)(using tag: ClassTag[T]): Option[T] = x match {
      |    case tag(t) => Some(t)
      |    case _ => None
      |  }
      |  def days(s: String): Int = s match {
      |    case Names.Day(m, d) => m.toInt + d.toInt
      |    case _ => 0
      |  }
      |}
      |
      |@main def appleMain(): Unit = {
      |  val r = if (Asked.days("1-2") > 0) new Reader(3) else new Reader("x")
      |  println(r.read + Kept.made.name + Asked.only[Names.Preset](Kept.made).isDefined.toString + (1, "a").hashCode.toString)
      |}
      |""".stripMargin

  private def emit(target: String, name: String, source: String): (Emitter, String) = {
    val at = Files.createDirectories(dir.resolve(s"$name-$target"))
    val file = Files.write(at.resolve(s"$name.scala"), source.getBytes(StandardCharsets.UTF_8)).toString
    val classes = Files.createDirectories(at.resolve("classes"))
    dotty.tools.dotc.Main.process(Array("-d", classes.toString, "-Yretain-trees", "-classpath", classpath, file))
      .hasErrors shouldBe false
    val out = at.resolve("out")
    val emitter: Emitter = if (target == "swift") new SwiftEmitter(out, None, "more") else new RokuEmitter(out, None, "more")
    val tasty = Files.walk(classes).iterator().asScala.map(_.toString).filter(_.endsWith(".tasty")).toList.sorted
    TastyInspector.inspectAllTastyFiles(tasty, Nil, classpath.split(java.io.File.pathSeparator).toList)(emitter) shouldBe
      true
    emitter.writeOutput()
    val code = Files.walk(out).iterator().asScala.filter(Files.isRegularFile(_))
      .map(p => new String(Files.readAllBytes(p), StandardCharsets.UTF_8)).mkString("\n")
    (emitter, code)
  }

  "A Some of None" should {
    "be told from None in the Swift, where it is made, matched and flattened" in {
      val (emitter, code) = emit("swift", "Nested", nested)
      emitter.unsupported shouldBe Nil
      code should include("_someOf(")
      code should include("_someValue(")
    }
    "be a named gap on a Roku" in {
      val (emitter, _) = emit("roku", "Nested", nested)
      emitter.unsupported.exists(_.contains("Some of an Option")) shouldBe true
    }
  }

  "The Swift" should {
    lazy val (emitter, code) = emit("swift", "Apple", apple)
    "name no function that nothing defines" in {
      emitter.unsupported shouldBe Nil
    }
    "make a case class through a val that is its companion" in {
      code should not include "Preset_apply("
      code should not include "Names_Preset()"
    }
    "write what only a second constructor calls, and nothing for an object in a class" in {
      code should include("func ReaderObj_asText(")
      code should include("Reader_new__1(V.vInt(3))")
      code should not include "Codes__new("
    }
    "match a regular expression's groups and a class by its tag" in {
      code should include("_regexCase(")
      code should include("_tagHas(")
      code should include("_classTag(")
    }
  }
}
