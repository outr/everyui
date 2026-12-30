package everyui.compiler

import org.scalatest.BeforeAndAfterAll
import org.scalatest.matchers.should.Matchers
import org.scalatest.wordspec.AnyWordSpec

import java.io.{ByteArrayOutputStream, PrintStream}
import java.net.URLClassLoader
import java.nio.charset.StandardCharsets
import java.nio.file.{Files, Path, Paths}
import java.util.concurrent.TimeUnit
import java.util.zip.{ZipEntry, ZipOutputStream}
import scala.jdk.CollectionConverters.*
import scala.tasty.inspector.TastyInspector

/** Classes and objects of one program whose names differ in their case alone, which are one name to BrightScript (an
  * app's `Trickplay` and everyui.trickplay's `TrickPlay` were each `TrickplayObj__lessinit_greater_default_3`, a compile
  * error on the device): each has functions of its own, its defaults, its companion's and its object's, and a pattern tells
  * them apart, in the program's run on the JVM and, emitted, in brs-engine (`brs-cli`, named by EVERYUI_BRS_CLI or found on
  * the PATH). And what cannot be told apart, an object's members named so, is a gap, which a strict emit fails on. */
class NameCaseSpec extends AnyWordSpec with Matchers with BeforeAndAfterAll {
  private val dir = Files.createTempDirectory("everyui-name-case")

  override def afterAll(): Unit = Files.walk(dir).iterator().asScala.toList.reverse.foreach(Files.delete)

  private val source =
    """package probe.lib {
      |  case class TrickPlay(url: String, width: Int = 320, every: Double = 10.0) {
      |    def said: String = "lib " + url + " " + width
      |  }
      |  object TrickPlay { def at(url: String): TrickPlay = TrickPlay(url, 640) }
      |  object Marks { def count(n: Int): String = "marks " + n }
      |}
      |package probe.api {
      |  case class Trickplay(id: Int, name: String = "none", rows: Int = 5)
      |  object Trickplay { def at(id: Int): Trickplay = Trickplay(id, "at") }
      |  object MARKS { def count(n: Int): String = "MARKS " + n * 2 }
      |}
      |package probe {
      |  object Probe {
      |    def which(x: Any): String = x match {
      |      case t: lib.TrickPlay => t.said
      |      case t: api.Trickplay => "api " + t.id + " " + t.name + " " + t.rows
      |      case _ => "neither"
      |    }
      |    def run(): Unit = {
      |      println("NC lib " + which(lib.TrickPlay("a")) + "|" + which(lib.TrickPlay.at("b")))
      |      println("NC api " + which(api.Trickplay(7)) + "|" + which(api.Trickplay.at(8)))
      |      println("NC every " + (lib.TrickPlay("a").every > 9.0))
      |      println("NC marks " + lib.Marks.count(3) + "|" + api.MARKS.count(3))
      |      println("NC done")
      |    }
      |  }
      |}
      |@main def nameCaseMain(): Unit = probe.Probe.run()
      |""".stripMargin

  private val classpath =
    (List(classOf[scala.Option[?]], classOf[scala.deriving.Mirror]).map(c =>
      Path.of(c.getProtectionDomain.getCodeSource.getLocation.toURI).toString) :+ System.getProperty("java.class.path"))
      .mkString(java.io.File.pathSeparator)

  private def compiled(name: String, program: String): Path = {
    val src = dir.resolve(name + ".scala")
    Files.write(src, program.getBytes(StandardCharsets.UTF_8))
    val out = Files.createDirectories(dir.resolve(name + "-classes"))
    dotty.tools.dotc.Main.process(Array("-d", out.toString, "-Yretain-trees", "-classpath", classpath, src.toString))
      .hasErrors shouldBe false
    out
  }
  private lazy val classes: Path = compiled("probe", source)

  private def emitted(name: String, from: Path): (Emitter, Path) = {
    val out = dir.resolve(name + "-roku")
    val emitter = new RokuEmitter(out, None, name)
    val tasty = Files.walk(from).iterator().asScala.map(_.toString).filter(_.endsWith(".tasty")).toList.sorted
    TastyInspector.inspectAllTastyFiles(tasty, Nil, classpath.split(java.io.File.pathSeparator).toList)(emitter) shouldBe true
    emitter.writeOutput()
    (emitter, out)
  }
  private lazy val probe: (Emitter, Path) = emitted("names", classes)

  private def code(out: Path, suffix: String): String =
    Files.walk(out).iterator().asScala.filter(_.toString.endsWith(suffix)).toList.sorted
      .map(p => new String(Files.readAllBytes(p), StandardCharsets.UTF_8)).mkString("\n")

  private def ncLines(output: String): List[String] =
    output.linesIterator.map(_.replace("\r", "")).filter(_.startsWith("NC ")).toList

  private lazy val jvm: List[String] = {
    val loader = new URLClassLoader(Array(classes.toUri.toURL), getClass.getClassLoader)
    val bytes = new ByteArrayOutputStream()
    Console.withOut(new PrintStream(bytes, true, StandardCharsets.UTF_8)) {
      loader.loadClass("probe.Probe").getMethod("run").invoke(null)
    }
    ncLines(bytes.toString(StandardCharsets.UTF_8))
  }

  private def brsCli: Option[String] =
    sys.env.get("EVERYUI_BRS_CLI").filter(p => Files.isExecutable(Paths.get(p))).orElse {
      sys.env.getOrElse("PATH", "").split(java.io.File.pathSeparator).map(Paths.get(_, "brs-cli"))
        .find(Files.isExecutable(_)).map(_.toString)
    }

  /** The channel in `out`, zipped and run in brs-engine until it prints its last line or an error: its `NC` lines. */
  private def runRoku(cli: String, out: Path): List[String] = {
    val zip = dir.resolve("channel.zip")
    val zos = new ZipOutputStream(Files.newOutputStream(zip))
    try Files.walk(out).iterator().asScala.filter(Files.isRegularFile(_)).foreach { f =>
      zos.putNextEntry(new ZipEntry(out.relativize(f).toString))
      zos.write(Files.readAllBytes(f))
      zos.closeEntry()
    } finally zos.close()
    val log = dir.resolve("brs.log")
    val p = new ProcessBuilder(cli, zip.toString).redirectErrorStream(true).redirectOutput(log.toFile).start()
    def text = new String(Files.readAllBytes(log), StandardCharsets.UTF_8)
    val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(180)
    while (p.isAlive && System.nanoTime() < deadline &&
      !text.linesIterator.exists(l => l.startsWith("NC done") || l.contains("[error]")))
      p.waitFor(200, TimeUnit.MILLISECONDS)
    p.destroyForcibly().waitFor()
    withClue(text) {
      text should not include "[error]"
    }
    ncLines(text)
  }

  "The Roku emitter" should {
    "run the program on the JVM first" in {
      jvm shouldBe List(
        "NC lib lib a 320|lib b 640",
        "NC api api 7 none 5|api 8 at 5",
        "NC every true",
        "NC marks marks 3|MARKS 6",
        "NC done")
    }
    "give classes and objects that differ in their case alone functions of their own, with no gap" in {
      val (roku, out) = probe
      roku.unsupported shouldBe Nil
      RokuEmitter.doubled(List(code(out, ".brs").replaceAll("(?i)(sub|function) (init|runtask)\\(", "$1 _("))) shouldBe Nil
    }
    "run them as the JVM does, on a Roku" in {
      val cli = brsCli.getOrElse(cancel("brs-engine's brs-cli is not installed (EVERYUI_BRS_CLI or the PATH)"))
      runRoku(cli, probe._2) shouldBe jvm
    }
  }

  "Functions of one name but for case" should {
    "be found among a component's scripts, however they are written, and calls and comments not" in {
      RokuEmitter.doubled(List("function Ab_c(x)\n  return ab_C(x)\nend function\nsub other()\nend sub",
        "' function other()\nFunction aB_C (y as object) as dynamic\nend function")) shouldBe List(List("Ab_c", "aB_C"))
    }
    "be a gap, named, where the emitter has no other name for them" in {
      val members = """package gap {
        |  object Tints {
        |    def deep(n: Int): Int = n + 1
        |    def Deep(n: Int): Int = n + 2
        |  }
        |}
        |@main def gapMain(): Unit = println(gap.Tints.deep(1) + gap.Tints.Deep(1))
        |""".stripMargin
      val (roku, _) = emitted("gap", compiled("gap", members))
      roku.unsupported should have size 1
      roku.unsupported.head should include("Tints_deep, Tints_Deep")
    }
  }
}
