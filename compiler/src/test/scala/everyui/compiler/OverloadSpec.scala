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

/** Overloads of one name and one arity, told apart by their parameters' types, as Scala tells them apart: on an object
  * (`enable(categories: DebugCategory*)` and `enable(spec: String)`, as everyui.debug.Debug had), on a class of the
  * object model (its vtable named a slot by the name and arity alone, so the second overload's implementation took the
  * first's slot and every call of either ran it, a String reaching the varargs one as its list) and through a trait,
  * varargs against a single parameter among them. The program runs on the JVM and, emitted, in brs-engine (`brs-cli`,
  * named by EVERYUI_BRS_CLI or found on the PATH), and its lines must be the same; the Swift, which runs on a Mac
  * alone, is held to the same names. */
class OverloadSpec extends AnyWordSpec with Matchers with BeforeAndAfterAll {
  private val dir = Files.createTempDirectory("everyui-overloads")

  override def afterAll(): Unit = Files.walk(dir).iterator().asScala.toList.reverse.foreach(Files.delete)

  private val source =
    """package probe {
      |  enum Cat { case A, B, C }
      |  object Switch {
      |    var on: Set[Cat] = Set.empty
      |    var said: List[String] = Nil
      |    def enable(cats: Cat*): Unit = on = on ++ cats.toSet
      |    def enable(spec: String): Unit = {
      |      said = said :+ spec
      |      on = on ++ spec.split(",").toList.map(n => Cat.valueOf(n)).toSet
      |    }
      |    def put(x: Int): String = "int " + x
      |    def put(x: String): String = "string " + x
      |    def put(x: Int, y: Int): String = "two " + (x + y)
      |  }
      |  trait Shape {
      |    def area(scale: Int): Int
      |    def area(label: String): String
      |    def tag(xs: String*): String = "shape " + xs.mkString("+")
      |    def tag(x: Int): String = "shape n" + x
      |  }
      |  class Square(side: Int) extends Shape {
      |    def area(scale: Int): Int = side * side * scale
      |    def area(label: String): String = label + side
      |    override def tag(x: Int): String = "square n" + x
      |  }
      |  class Circle(r: Int) extends Shape {
      |    def area(scale: Int): Int = 3 * r * r * scale
      |    def area(label: String): String = label + "r" + r
      |    override def tag(xs: String*): String = "circle " + xs.mkString("+")
      |  }
      |  object Probe {
      |    def run(): Unit = {
      |      Switch.enable("A")
      |      Switch.enable(Cat.B)
      |      Switch.enable()
      |      Switch.enable(List(Cat.C)*)
      |      println("OV said " + Switch.said.mkString("|"))
      |      println("OV on " + Switch.on.toList.map(_.toString).sorted.mkString(","))
      |      println("OV put " + Switch.put(1) + "|" + Switch.put("s") + "|" + Switch.put(1, 2))
      |      val shapes: List[Shape] = List(new Square(3), new Circle(2))
      |      shapes.foreach { s =>
      |        println("OV area " + s.area(2) + "|" + s.area("side"))
      |        println("OV tag " + s.tag("a", "b") + "|" + s.tag(5) + "|" + s.tag("solo") + "|" + s.tag())
      |      }
      |      println("OV done")
      |    }
      |  }
      |}
      |@main def overloadMain(): Unit = probe.Probe.run()
      |""".stripMargin

  private val classpath =
    (List(classOf[scala.Option[?]], classOf[scala.deriving.Mirror]).map(c =>
      Path.of(c.getProtectionDomain.getCodeSource.getLocation.toURI).toString) :+ System.getProperty("java.class.path"))
      .mkString(java.io.File.pathSeparator)

  private lazy val classes: Path = {
    val src = dir.resolve("Probe.scala")
    Files.write(src, source.getBytes(StandardCharsets.UTF_8))
    val out = Files.createDirectories(dir.resolve("classes"))
    dotty.tools.dotc.Main.process(Array("-d", out.toString, "-Yretain-trees", "-classpath", classpath, src.toString))
      .hasErrors shouldBe false
    out
  }

  private def emit(target: String): (Emitter, Path) = {
    val out = dir.resolve(s"out-$target")
    val emitter: Emitter =
      if (target == "swift") new SwiftEmitter(out, None, "overloads") else new RokuEmitter(out, None, "overloads")
    val tasty = Files.walk(classes).iterator().asScala.map(_.toString).filter(_.endsWith(".tasty")).toList.sorted
    TastyInspector.inspectAllTastyFiles(tasty, Nil, classpath.split(java.io.File.pathSeparator).toList)(emitter) shouldBe true
    emitter.writeOutput()
    (emitter, out)
  }

  private def code(out: Path, suffix: String): String =
    Files.walk(out).iterator().asScala.filter(_.toString.endsWith(suffix)).toList.sorted
      .map(p => new String(Files.readAllBytes(p), StandardCharsets.UTF_8)).mkString("\n")

  private def ovLines(output: String): List[String] =
    output.linesIterator.map(_.replace("\r", "")).filter(_.startsWith("OV ")).toList

  private lazy val jvm: List[String] = {
    val loader = new URLClassLoader(Array(classes.toUri.toURL), getClass.getClassLoader)
    val bytes = new ByteArrayOutputStream()
    Console.withOut(new PrintStream(bytes, true, StandardCharsets.UTF_8)) {
      loader.loadClass("probe.Probe").getMethod("run").invoke(null)
    }
    ovLines(bytes.toString(StandardCharsets.UTF_8))
  }

  private def brsCli: Option[String] =
    sys.env.get("EVERYUI_BRS_CLI").filter(p => Files.isExecutable(Paths.get(p))).orElse {
      sys.env.getOrElse("PATH", "").split(java.io.File.pathSeparator).map(Paths.get(_, "brs-cli"))
        .find(Files.isExecutable(_)).map(_.toString)
    }

  /** The channel in `out`, zipped and run in brs-engine until it prints its last line or an error: its `OV` lines. */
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
      !text.linesIterator.exists(l => l.startsWith("OV done") || l.contains("[error]")))
      p.waitFor(200, TimeUnit.MILLISECONDS)
    p.destroyForcibly().waitFor()
    withClue(text) {
      text should not include "[error]"
    }
    ovLines(text)
  }

  "The Roku and Swift emitters" should {
    "run the program on the JVM first" in {
      jvm shouldBe List(
        "OV said A",
        "OV on A,B,C",
        "OV put int 1|string s|two 3",
        "OV area 18|side3",
        "OV tag shape a+b|square n5|shape solo|shape ",
        "OV area 24|sider2",
        "OV tag circle a+b|shape n5|circle solo|circle ",
        "OV done")
    }
    "give each overload of an object, a class and a trait its own function and slot, with no gap" in {
      val (roku, rokuOut) = emit("roku")
      roku.unsupported shouldBe Nil
      // spaces taken out, as the Roku's emit compacts its own
      val brs = code(rokuOut, ".brs").replace(" ", "")
      brs should include("functionSwitch_enable__1_Seq(")
      brs should include("functionSwitch_enable__1_String(")
      // each implementation in a slot of its own, both in Square's and in Circle's table
      for (slot <- List("area__1_Int", "area__1_String", "tag__1_Seq", "tag__1_Int"))
        brs should include(s"vt.$slot=")
      val (swift, swiftOut) = emit("swift")
      swift.unsupported shouldBe Nil
      val sw = code(swiftOut, ".swift")
      sw should include("Switch_enable__1_Seq(")
      sw should include("Switch_enable__1_String(")
      for (slot <- List("area__1_Int", "area__1_String", "tag__1_Seq", "tag__1_Int")) sw should include(slot)
    }
    "call the overload Scala chose, on a Roku" in {
      val cli = brsCli.getOrElse(cancel("brs-engine's brs-cli is not installed (EVERYUI_BRS_CLI or the PATH)"))
      runRoku(cli, emit("roku")._2) shouldBe jvm
    }
  }
}
