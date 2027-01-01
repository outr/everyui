package everyui.compiler

import org.scalatest.BeforeAndAfterAll
import org.scalatest.matchers.should.Matchers
import org.scalatest.wordspec.AnyWordSpec

import java.nio.charset.StandardCharsets
import java.nio.file.{Files, Path}
import scala.jdk.CollectionConverters.*
import scala.tasty.inspector.TastyInspector

/** A library compiled through with a class of it left out (Spice's durable socket without its FileChannel, which is
  * java.nio's), and what an app's Swift names that nothing defines. A program that never asks for what makes one of the
  * class has no gap, though a method of its own has the name of the library's; one that asks is told where it is made. */
class LeftOutSpec extends AnyWordSpec with Matchers with BeforeAndAfterAll {
  private val dir = Files.createTempDirectory("everyui-left-out")

  override def afterAll(): Unit = Files.walk(dir).iterator().asScala.toList.reverse.foreach(Files.delete)

  private val classpath =
    (List(classOf[scala.Option[?]], classOf[scala.deriving.Mirror], classOf[fabric.Json]).map(c =>
      Path.of(c.getProtectionDomain.getCodeSource.getLocation.toURI).toString) :+ System.getProperty("java.class.path"))
      .mkString(java.io.File.pathSeparator)

  private val library =
    """package socket
      |final class Channel[F](owner: Socket) {
      |  def accept(text: String): Unit = ()
      |  def reset(): Unit = ()
      |  def pending: Int = 0
      |}
      |class Socket {
      |  private var held: Channel[?] = null
      |  def files[F](name: String): Channel[F] = {
      |    if (held == null) held = new Channel[F](this)
      |    held.asInstanceOf[Channel[F]]
      |  }
      |  def heard(text: String): Int = {
      |    if (held != null) held.accept(text)
      |    if (held != null) held.reset()
      |    if (held == null) 0 else held.pending
      |  }
      |}
      |class Client(val protocol: Socket) {
      |  def files[F](name: String): Channel[F] = protocol.files[F](name)
      |}
      |""".stripMargin

  private def app(name: String, asked: String): String =
    s"""package $name
      |class Folder { def files(name: String): List[String] = List(name) }
      |@main def ${name}Main(): Unit = {
      |  val client = new socket.Client(new socket.Socket)
      |  println(client.protocol.heard("a").toString + new Folder().files("b").mkString)
      |  $asked
      |}
      |""".stripMargin

  private val named =
    """package named
      |import fabric.*
      |import fabric.filter.{RemoveEmptyFilter, RemoveNullsFilter}
      |import scala.concurrent.ExecutionContext
      |object Work {
      |  given context: ExecutionContext = ExecutionContext.parasitic
      |  val Day = "[0-9]+".r
      |  def waits(ms: Long): Option[scala.concurrent.duration.FiniteDuration] =
      |    if (ms > 0) scala.Some(scala.concurrent.duration.FiniteDuration(ms, "ms")) else scala.None
      |  def minutes: Long = scala.concurrent.duration.DurationInt(2).minutes.toMillis
      |  def dayless(s: String): Boolean = !Day.findFirstIn(s).nonEmpty
      |  def kind(x: Any): String = x match {
      |    case p: Product if !p.isInstanceOf[Any] || p.productArity > 0 => "product"
      |    case _ => "other"
      |  }
      |  def whole(d: BigDecimal): Boolean = d.isValidLong && BigInt(3).isValidInt
      |  def sent(j: Json): Json = j.filterOne(RemoveNullsFilter)
      |  def both(j: Json): Option[Json] = j.filter(RemoveNullsFilter && RemoveEmptyFilter)
      |}
      |class Screen(val title: String) {
      |  private var open: List[String] = Nil
      |  object tabs {
      |    def +=(t: String): Unit = open = open :+ (title + t)
      |    def seed(all: List[String]): Unit = open = all.filter(_ != title)
      |  }
      |  def shown: String = { tabs += "a"; tabs.seed(open); open.mkString }
      |}
      |@main def namedMain(): Unit = {
      |  println(Work.waits(5).isDefined.toString + Work.minutes + Work.dayless("a") + Work.kind(Some(1)) + Work.whole(BigDecimal(1)))
      |  println(Work.context == null)
      |  println(Work.sent(obj("a" -> Null)).toString + Work.both(obj()).isEmpty)
      |  val screen = new Screen("s")
      |  screen.tabs.seed(Nil)
      |  println(screen.shown)
      |}
      |""".stripMargin

  private def compiled(name: String, source: String, more: List[Path]): Path = {
    val file = Files.write(dir.resolve(s"$name.scala"), source.getBytes(StandardCharsets.UTF_8)).toString
    val out = Files.createDirectories(dir.resolve(name))
    val on = (more.map(_.toString) :+ classpath).mkString(java.io.File.pathSeparator)
    dotty.tools.dotc.Main.process(Array("-d", out.toString, "-Yretain-trees", "-classpath", on, file)).hasErrors shouldBe false
    out
  }
  private def tasty(in: Path): List[String] =
    Files.walk(in).iterator().asScala.map(_.toString).filter(_.endsWith(".tasty")).toList.sorted

  private def emit(name: String, source: String, through: List[Path]): (Emitter, String) = {
    val classes = compiled(name, source, through)
    val out = dir.resolve(name + "-out")
    val emitter = new SwiftEmitter(out, None, name)
    // (the class left out is on the classpath still, as a library's jar is)
    val files = tasty(classes) ++ through.flatMap(tasty).filterNot(_.endsWith("Channel.tasty"))
    val on = (classes :: through).map(_.toString) ++ classpath.split(java.io.File.pathSeparator)
    TastyInspector.inspectAllTastyFiles(files, Nil, on)(emitter) shouldBe true
    emitter.writeOutput()
    (emitter, new String(Files.readAllBytes(out.resolve("App.swift")), StandardCharsets.UTF_8))
  }

  private lazy val through = List(compiled("library", library, Nil))

  "A class left out of a library" should {
    "be no gap where the program never reaches the making of one" in {
      val (emitter, code) = emit("quiet", app("quiet", ""), through)
      emitter.unsupported shouldBe Nil
      code should not include "Channel_"
      code should include("RtDead(V.vStr(\"Channel.accept\"))")
      code should not include "func Socket_files("
    }
    "be a gap named where it is made, where the program does" in {
      val (emitter, _) = emit("asking", app("asking", "client.files[Int](\"c\")"), through)
      emitter.unsupported.count(_.startsWith("unsupported: new socket.Channel, a class not among what is compiled (")) shouldBe 1
      emitter.unsupported.exists(_.startsWith("unsupported: accept on socket.Channel")) shouldBe true
      emitter.unsupported.exists(_.contains("nothing defines")) shouldBe false
    }
  }

  "The Swift of what is named by its path, or read of an instance" should {
    lazy val (emitter, code) = emit("named", named, Nil)
    "name nothing that is not defined" in {
      emitter.unsupported shouldBe Nil
    }
    "make a duration of its unit's word" in {
      code should include("RtDuration(")
    }
    "have no two `!` together, and ask no Bool whether it is true" in {
      code should not include "!!"
      code should not include "true.rtTrue"
    }
    "make a class's object for the instance it is read of, with the instance to read" in {
      code should include("func tabs__module(_ __outer: V)")
      code should include("tabs__module(this)")
      code should include("tabs__module(screen)")
    }
    "take fabric's filters by their names" in {
      code should include("_json_filterOne(j, rtArr([V.vStr(\"RemoveNullsFilter\")]))")
      code should include("_json_filter(")
      code should include("_decFits(")
    }
  }
}
