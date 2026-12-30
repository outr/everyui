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

/** A String taken as a collection of its characters (StringOps), as the JVM takes it: what answers with a String there
  * answers with one on a Roku (`slice` there walked it as a list and failed: "FOR EACH value is not an enumerable
  * object"). The program runs on the JVM and, emitted, in brs-engine (`brs-cli`, named by EVERYUI_BRS_CLI or found on
  * the PATH), and its lines must be the same. */
class StringOpsSpec extends AnyWordSpec with Matchers with BeforeAndAfterAll {
  private val dir = Files.createTempDirectory("everyui-string-ops")

  override def afterAll(): Unit = Files.walk(dir).iterator().asScala.toList.reverse.foreach(Files.delete)

  private val source =
    """package probe {
      |  import scala.util.Try
      |  object Probe {
      |    var s: String = ""
      |    var w: String = ""
      |    var none: String = "x"
      |    def say(name: String, f: () => String): Unit = println("ST " + name + " " + Try(f()).getOrElse("failed"))
      |    def run(): Unit = {
      |      s = "2026-12-30T08:00:00"
      |      w = "hello"
      |      none = ""
      |      say("slice", () => s.slice(8, 10))
      |      say("sliceEdges", () => s.slice(-3, 4) + "|" + s.slice(17, 99) + "|" + s.slice(5, 2) + "|" + s.slice(40, 50) + "|")
      |      say("sliceEmpty", () => none.slice(0, 3) + "|")
      |      say("take", () => s.take(4) + s.take(-1))
      |      say("drop", () => s.drop(17))
      |      say("dropRight", () => s.dropRight(15))
      |      say("head", () => s.head.toString)
      |      say("last", () => s.last.toString)
      |      say("headOption", () => s.headOption.map(_.toString).getOrElse("-") + none.headOption.map(_.toString).getOrElse("-"))
      |      say("lastOption", () => s.lastOption.map(_.toString).getOrElse("-") + none.lastOption.map(_.toString).getOrElse("-"))
      |      say("tail", () => w.tail)
      |      say("reverse", () => w.reverse)
      |      say("takeWhile", () => s.takeWhile(_ != 'T'))
      |      say("dropWhile", () => s.dropWhile(_ != 'T'))
      |      say("filter", () => s.filter(_.isDigit))
      |      say("filterNot", () => s.filterNot(_.isDigit))
      |      say("map", () => w.map(_.toUpper))
      |      say("flatMap", () => w.flatMap(c => c.toString + c.toString))
      |      say("exists", () => s.exists(_ == 'T').toString)
      |      say("forall", () => s.forall(_.isDigit).toString)
      |      say("count", () => s.count(_ == '0').toString)
      |      say("find", () => s.find(_ == 'T').map(_.toString).getOrElse("-"))
      |      say("indexWhere", () => s.indexWhere(_ == 'T').toString)
      |      say("contains", () => s.contains("T0").toString + s.contains('T'))
      |      say("distinct", () => w.distinct)
      |      say("sorted", () => w.sorted)
      |      say("zipWithIndex", () => w.zipWithIndex.map((c, i) => c.toString + i).mkString(","))
      |      say("mkString", () => w.mkString("-") + w.mkString)
      |      say("foldLeft", () => w.foldLeft("")((a, c) => c.toString + a))
      |      say("toList", () => w.toList.map(_.toString).mkString(","))
      |      say("toSet", () => w.toSet.size.toString)
      |      say("foreach", () => { var n = 0; w.foreach(c => n += c.toInt); n.toString })
      |      say("indices", () => w.indices.map(_.toString).mkString(","))
      |      say("nonEmpty", () => w.nonEmpty.toString + none.isEmpty)
      |      say("patch", () => w.patch(1, "E", 2))
      |      say("stripped", () => "  x ".trim.length.toString)
      |      say("apply", () => w(1).toString + w.charAt(2))
      |      say("size", () => w.size.toString + "," + w.length + "," + none.size)
      |      say("times", () => w * 2)
      |      say("applyPast", () => w(9).toString)
      |      say("headOfNone", () => none.head.toString)
      |      say("init", () => w.init)
      |      say("appended", () => w :+ '!')
      |      say("prepended", () => '!' +: w)
      |      say("concat", () => (w ++ "ab") + w.concat("cd"))
      |      say("sortBy", () => w.sortBy(c => -c.toInt))
      |      say("sortWith", () => w.sortWith(_ > _))
      |      say("mapNumbers", () => w.map(_.toInt).mkString(","))
      |      say("flatMapList", () => w.flatMap(c => List(c.toInt, 1)).mkString(","))
      |      say("zip", () => w.zip("abc").map((a, b) => a.toString + b).mkString(","))
      |      say("max", () => w.max.toString + w.min)
      |      say("toArray", () => w.toArray.length.toString)
      |      say("toSeq", () => w.toSeq.map(_.toString).mkString(","))
      |      say("asSeq", () => { val q: Seq[Char] = w; q.length.toString + q.contains('e') + q.head })
      |      say("foldRight", () => w.reduceLeft((a, b) => if (a > b) a else b).toString)
      |      say("splitChars", () => (for (c <- w if c != 'l') yield c.toUpper).mkString)
      |      println("ST done")
      |    }
      |  }
      |}
      |@main def stringOpsMain(): Unit = probe.Probe.run()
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
  private lazy val probe: (Emitter, Path) = emitted("strings", classes)

  private def code(out: Path, suffix: String): String =
    Files.walk(out).iterator().asScala.filter(_.toString.endsWith(suffix)).toList.sorted
      .map(p => new String(Files.readAllBytes(p), StandardCharsets.UTF_8)).mkString("\n")

  private def stLines(output: String): List[String] =
    output.linesIterator.map(_.replace("\r", "")).filter(_.startsWith("ST ")).toList

  private lazy val jvm: List[String] = {
    val loader = new URLClassLoader(Array(classes.toUri.toURL), getClass.getClassLoader)
    val bytes = new ByteArrayOutputStream()
    Console.withOut(new PrintStream(bytes, true, StandardCharsets.UTF_8)) {
      loader.loadClass("probe.Probe").getMethod("run").invoke(null)
    }
    stLines(bytes.toString(StandardCharsets.UTF_8))
  }

  private def brsCli: Option[String] =
    sys.env.get("EVERYUI_BRS_CLI").filter(p => Files.isExecutable(Paths.get(p))).orElse {
      sys.env.getOrElse("PATH", "").split(java.io.File.pathSeparator).map(Paths.get(_, "brs-cli"))
        .find(Files.isExecutable(_)).map(_.toString)
    }

  /** The channel in `out`, zipped and run in brs-engine until it prints its last line or an error: its `ST` lines. */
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
      !text.linesIterator.exists(l => l.startsWith("ST done") || l.contains("[error]")))
      p.waitFor(200, TimeUnit.MILLISECONDS)
    p.destroyForcibly().waitFor()
    withClue(text) {
      text should not include "[error]"
    }
    stLines(text)
  }

  "A String taken as its characters" should {
    "be emitted for an Apple device with no gap" in {
      val out = dir.resolve("strings-swift")
      val swift = new SwiftEmitter(out, None, "strings")
      val tasty = Files.walk(classes).iterator().asScala.map(_.toString).filter(_.endsWith(".tasty")).toList.sorted
      TastyInspector.inspectAllTastyFiles(tasty, Nil, classpath.split(java.io.File.pathSeparator).toList)(swift) shouldBe true
      swift.writeOutput()
      swift.unsupported shouldBe Nil
    }
    "answer on a Roku as on the JVM, with no gap" in {
      val (roku, out) = probe
      roku.unsupported shouldBe Nil
      val cli = brsCli.getOrElse(cancel("brs-engine's brs-cli is not installed (EVERYUI_BRS_CLI or the PATH)"))
      runRoku(cli, out) shouldBe jvm
    }
  }
}
