package everyui.compiler

import org.scalatest.BeforeAndAfterAll
import org.scalatest.matchers.should.Matchers
import org.scalatest.wordspec.AnyWordSpec

import java.nio.charset.StandardCharsets
import java.nio.file.{Files, Path}
import scala.jdk.CollectionConverters.*
import scala.tasty.inspector.TastyInspector

/** What an app ran wrong with no gap to say so: a test for a type that a value here cannot answer, and a method called that
  * no class has. What both targets do right is run in the reactive-test suite (Silent); here is what is a gap, and what
  * the Swift alone has. */
class SilentSpec extends AnyWordSpec with Matchers with BeforeAndAfterAll {
  private val dir = Files.createTempDirectory("everyui-silent")

  override def afterAll(): Unit = Files.walk(dir).iterator().asScala.toList.reverse.foreach(Files.delete)

  private val classpath =
    (List(classOf[scala.Option[?]], classOf[scala.deriving.Mirror]).map(c =>
      Path.of(c.getProtectionDomain.getCodeSource.getLocation.toURI).toString) :+ System.getProperty("java.class.path"))
      .mkString(java.io.File.pathSeparator)

  private val guesses =
    """package guesses
      |object Probe {
      |  def option(x: Any): String = x match {
      |    case o: Option[?] => "option"
      |    case _ => "other"
      |  }
      |  def some(x: Any): String = x match {
      |    case Some(v) => "some"
      |    case _ => "other"
      |  }
      |  def set(x: Any): Boolean = x.isInstanceOf[Set[?]]
      |  def sorts(x: Any): String = x match {
      |    case l: List[?] => "list"
      |    case v: Vector[?] => "vector"
      |    case _ => "other"
      |  }
      |  def held(o: Option[Any]): String = o match {
      |    case s: Some[?] => "some"
      |    case None => "none"
      |  }
      |  def pair(t: (Option[Int], Any)): String = t match {
      |    case (o: Option[Int], n: Int) => "right " + o.isEmpty.toString
      |    case _ => "other"
      |  }
      |}
      |@main def guessesMain(): Unit =
      |  println(Probe.option(1) + Probe.some(2) + Probe.set(3) + Probe.sorts(4) + Probe.held(None) + Probe.pair((None, 1)))
      |""".stripMargin

  private val told =
    """package told
      |class Unmade(val name: String) { def words: String = name; def size(n: Int): Int = n }
      |object Probe {
      |  val Clock = "(\\d+):(\\d+) (am|pm)".r
      |  def hours(s: String): List[Int] = Clock.findAllMatchIn(s).flatMap { m =>
      |    Option.when(m.start >= 0)((m.group(1).toInt % 12) + (if (m.group(3).equalsIgnoreCase("pm")) 12 else 0))
      |  }.toList
      |  def number(x: Any): String = x match {
      |    case d: BigDecimal => "decimal"
      |    case i: BigInt => "big"
      |    case n: Number => "number"
      |    case f: Function1[?, ?] => "function"
      |    case _ => "other"
      |  }
      |  def unmade(u: Unmade): String = if (u == null) "none" else u.words + u.size(1).toString
      |  def remembered(act: Any => Unit): Unit = {
      |    act(() => late())
      |    def late(): Unit = println("late")
      |  }
      |  def ran(f: () => Unit): String = try { f(); "ran" } catch { case e: OutOfMemoryError => "memory" }
      |}
      |@main def toldMain(): Unit = {
      |  println(Probe.hours("3:04 PM").mkString + Probe.number(BigDecimal(1)) + Probe.unmade(null) + Probe.ran(() => ()))
      |  Probe.remembered(_ => ())
      |}
      |""".stripMargin

  private def emit(target: String, name: String, source: String): (Emitter, String) = {
    val at = Files.createDirectories(dir.resolve(s"$name-$target"))
    val file = Files.write(at.resolve(s"$name.scala"), source.getBytes(StandardCharsets.UTF_8)).toString
    val classes = Files.createDirectories(at.resolve("classes"))
    dotty.tools.dotc.Main.process(Array("-d", classes.toString, "-Yretain-trees", "-classpath", classpath, file))
      .hasErrors shouldBe false
    val out = at.resolve("out")
    val emitter: Emitter = if (target == "swift") new SwiftEmitter(out, None, name) else new RokuEmitter(out, None, name)
    val tasty = Files.walk(classes).iterator().asScala.map(_.toString).filter(_.endsWith(".tasty")).toList.sorted
    TastyInspector.inspectAllTastyFiles(tasty, Nil, classpath.split(java.io.File.pathSeparator).toList)(emitter) shouldBe true
    emitter.writeOutput()
    val code = Files.walk(out).iterator().asScala.filter(Files.isRegularFile(_)).toList.sorted
      .map(p => new String(Files.readAllBytes(p), StandardCharsets.UTF_8)).mkString("\n")
    (emitter, code)
  }

  "A test that only a guess could answer" should {
    List("swift", "roku").foreach { target =>
      s"be a gap with its place ($target), and one its value's own type answers none" in {
        val (emitter, _) = emit(target, "guesses", guesses)
        def place(said: String): Int = """:(\d+)\)$""".r.findFirstMatchIn(said).map(_.group(1).toInt).getOrElse(0)
        val tests = emitter.unsupported.filter(_.startsWith("unsupported: a test for "))
        tests.map(t => t.drop("unsupported: a test for ".length).takeWhile(_ != ',') -> place(t)) should contain theSameElementsAs List(
          "scala.Option" -> 4, "scala.Some" -> 8, "scala.collection.immutable.Set" -> 11, "scala.collection.immutable.Vector" -> 14)
      }
    }
  }

  "What the Swift asks of a value and calls on it" should {
    lazy val (emitter, code) = emit("swift", "told", told)
    "leave no gap, nor a method that no class has" in {
      emitter.unsupported shouldBe Nil
    }
    "be by an exception's name, never that something was thrown" in {
      code should include("RtIsThrown(")
      code should include("V.vStr(\"OutOfMemoryError\")")
    }
    "compare a match's group by its text" in {
      code should include("_strSameCase(_matchGroup(")
    }
    "be dead where nothing makes one of the class" in {
      code should include("RtDead(V.vStr(\"Unmade.")
    }
    "make a local def before what is made of it" in {
      val body = code.linesIterator.dropWhile(!_.startsWith("func Probe_remembered(")).takeWhile(_ != "}").toList
      val made = body.indexWhere(_.trim.startsWith("late = "))
      made should be > 0
      made should be < body.indexWhere(_.contains("(act"))
    }
  }

  "SwiftEmitter.gaps" should {
    "name a method called that no object is given" in {
      val code = "func Shape_new() throws -> V {\n  let this: V = rtNew(V.vStr(\"Shape\"))\n  this[\"area\"] = rtFn(Shape_new)\n  return this\n}\n" +
        "func g(_ a: V) throws -> V {\n  _ = try a[\"area\"](a)\n  _ = try RtVcall1(a[\"shape\"], \"grown\", V.vStr(\"x, y\"))\n  return try a[\"enforced\"](a)\n}\n"
      SwiftEmitter.gaps(code) shouldBe List(
        "unsupported: no class has `enforced`, which the emitted Swift calls in `g`",
        "unsupported: no class has `grown`, which the emitted Swift calls in `g`")
    }
  }
}
