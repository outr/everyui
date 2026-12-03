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

/** A local `var` captured by what is made where it is (an anonymous class, a lambda, a local def, a
  * by-name argument, a lazy val) is one variable, as Scala's own closures make it one (`IntRef`, `ObjectRef`): a change
  * on either side is seen on the other. The emitters box such a var (`{ v: … }`), but only where its capture was found
  * inside a closure, a local def, a by-name argument or a local class whose owner is a method: an anonymous class made
  * in a val's initialiser (`val list = new CompletionList { def close() = did += "x" }`) is owned by the val, so its
  * var was not boxed, the class took a copy of its own, and on a Roku the change was never seen (seam Phase 2b's
  * completion probe used a `Var` until it was). Every local class whose owner is a term now counts.
  *
  * The program (src/test/resources/captured-vars) runs on the JVM, and its Roku channel in brs-engine (`brs-cli`, named
  * by EVERYUI_BRS_CLI or found on the PATH): every line must be the JVM's. The Swift shares the decision (its emitter is
  * derived from the Roku one); it is held to box the same vars, and runs on a Mac alone. A class with a name of its own
  * made in a method (`class Bumper { … }`), which neither emitter writes, was a call of a function no file defined on a
  * Roku; it is a gap now, as it was for Swift. */
class CapturedVarSpec extends AnyWordSpec with Matchers with BeforeAndAfterAll {
  private val dir = Files.createTempDirectory("everyui-captured-vars")

  override def afterAll(): Unit =
    Files.walk(dir).iterator().asScala.toList.reverse.foreach(Files.delete)

  private val classpath =
    (List(classOf[scala.Option[?]], classOf[scala.deriving.Mirror]).map(c =>
      Path.of(c.getProtectionDomain.getCodeSource.getLocation.toURI).toString) :+ System.getProperty("java.class.path"))
      .mkString(java.io.File.pathSeparator)

  /** `source` compiled with -Yretain-trees into a directory of its own. */
  private def compile(name: String, source: String): Path = {
    val src = Files.createDirectories(dir.resolve("src").resolve(name))
    val file = Files.write(src.resolve("Probe.scala"), source.getBytes(StandardCharsets.UTF_8)).toString
    val out = Files.createDirectories(dir.resolve(name))
    dotty.tools.dotc.Main.process(Array("-d", out.toString, "-Yretain-trees", "-classpath", classpath, file))
      .hasErrors shouldBe false
    out
  }

  private lazy val classes: Path = {
    val in = getClass.getResourceAsStream("/captured-vars/Captured.scala")
    try compile("captured", new String(in.readAllBytes(), StandardCharsets.UTF_8)) finally in.close()
  }

  // a class with a name of its own made in a method, which neither emitter writes
  private lazy val named: Path = compile("named",
    """package probe2 {
      |  object Named {
      |    def run(): Int = {
      |      var n = 0
      |      class Bumper {
      |        def bump(): Unit = n += 5
      |      }
      |      new Bumper().bump()
      |      n
      |    }
      |  }
      |}
      |@main def namedMain(): Unit = println(probe2.Named.run())
      |""".stripMargin)

  private def emit(target: String, classes: Path = classes): (Emitter, Path) = {
    val out = dir.resolve(s"${classes.getFileName}-$target")
    val emitter: Emitter =
      if (target == "swift") new SwiftEmitter(out, None, "captured") else new RokuEmitter(out, None, "captured")
    val tasty = Files.walk(classes).iterator().asScala.map(_.toString).filter(_.endsWith(".tasty")).toList.sorted
    TastyInspector.inspectAllTastyFiles(tasty, Nil, classpath.split(java.io.File.pathSeparator).toList)(emitter) shouldBe
      true
    emitter.writeOutput()
    (emitter, out)
  }

  private def cvLines(output: String): List[String] =
    output.linesIterator.map(_.replace("\r", "")).filter(_.startsWith("CV ")).toList

  private lazy val jvm: List[String] = {
    val loader = new URLClassLoader(Array(classes.toUri.toURL), getClass.getClassLoader)
    val bytes = new ByteArrayOutputStream()
    Console.withOut(new PrintStream(bytes, true, StandardCharsets.UTF_8)) {
      loader.loadClass("probe.Captured").getMethod("run").invoke(null)
    }
    cvLines(bytes.toString(StandardCharsets.UTF_8))
  }

  private def brsCli: Option[String] =
    sys.env.get("EVERYUI_BRS_CLI").filter(p => Files.isExecutable(Paths.get(p))).orElse {
      sys.env.getOrElse("PATH", "").split(java.io.File.pathSeparator).map(Paths.get(_, "brs-cli"))
        .find(Files.isExecutable(_)).map(_.toString)
    }

  /** The channel in `out`, zipped and run in brs-engine: its `CV` lines. */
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
    val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(120)
    while (p.isAlive && System.nanoTime() < deadline && !text.linesIterator.exists(l => l.startsWith("CV done") ||
      l.contains("[error]")))
      p.waitFor(200, TimeUnit.MILLISECONDS)
    p.destroyForcibly().waitFor()
    withClue(text) {
      text should not include "[error]"
    }
    cvLines(text)
  }

  private val fn = """^(?:function|sub|func) ([A-Za-z_][A-Za-z0-9_]*)\(.*""".r

  /** The locals an emitted file boxes, each as the function it is boxed in and its name, sorted. */
  private def boxed(code: String, box: scala.util.matching.Regex): List[String] = {
    var in = ""
    code.linesIterator.map(_.trim).flatMap {
      case fn(name) =>
        in = name
        None
      case box(name) => Some(s"$in.$name")
      case _ => None
    }.toList.sorted
  }

  private def read(out: Path, suffix: String): String =
    Files.walk(out).iterator().asScala.filter(_.toString.endsWith(suffix)).toList.sorted
      .map((p: Path) => new String(Files.readAllBytes(p), StandardCharsets.UTF_8)).mkString("\n")

  private lazy val roku = emit("roku")
  private lazy val swift = emit("swift")

  "A captured local var" should {
    "be one variable on the JVM, as Scala makes it" in {
      jvm shouldBe List(
        "CV anon.field 14",
        "CV anon.body 3",
        "CV anon.val ab",
        "CV anon.shared 11/11",
        "CV anon.lambda 6",
        "CV lambda.anon 6",
        "CV anon.nested 2/2",
        "CV anon.list 1,2",
        "CV anon.double 20/20",
        "CV lambda 4",
        "CV lambda.reads 9",
        "CV local.def 6",
        "CV by.name 8",
        "CV lazy 3",
        "CV anon.made 102",
        "CV done"
      )
    }
    "be emitted for a Roku and for Swift with no gap" in {
      roku._1.unsupported shouldBe Nil
      swift._1.unsupported shouldBe Nil
    }
    "be one variable on a Roku, whatever captured it" in {
      val cli = brsCli.getOrElse(cancel("brs-engine's brs-cli is not installed (EVERYUI_BRS_CLI or the PATH)"))
      runRoku(cli, roku._2) shouldBe jvm
    }
    "be boxed alike for a Roku and for Swift" in {
      val rokuBoxed = boxed(read(roku._2, ".brs"), """^([A-Za-z_][A-Za-z0-9_]*) ?= ?\{ v: \1 \}$""".r)
      val swiftBoxed = boxed(read(swift._2, ".swift"), """^([A-Za-z_][A-Za-z0-9_]*) = rtObj\(\["v": \1\]\)$""".r)
      // every var of the program is captured, one box each, but the lazy val's: a local lazy val is worked out where
      // it stands, in the same scope
      rokuBoxed.size shouldBe 14
      rokuBoxed should not contain "Captured_lazyLocal.n"
      swiftBoxed shouldBe rokuBoxed
    }
    "name a local class with a name of its own as a gap, which it was not on a Roku" in {
      val gap = "unsupported: the local class Bumper"
      emit("roku", named)._1.unsupported.exists(_.startsWith(gap)) shouldBe true
      emit("swift", named)._1.unsupported.exists(_.startsWith(gap)) shouldBe true
    }
  }
}
