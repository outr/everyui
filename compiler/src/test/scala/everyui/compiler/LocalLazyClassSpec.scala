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

/** A local `lazy val` is worked out the first time it is read, as on the JVM: the emitters worked it out where it
  * stood, so one with side effects ran them early, and one never read ran them all the same. Its box (`{ v, done, th }`)
  * is made where its block starts and given its initialiser, a thunk, where it stands; `RtLazy` works it out once.
  *
  * A class with a name of its own made in a method or a block (`class Bumper { … }`, then `new Bumper()`; a case class,
  * made by its companion, and an object, made where it is first named, as well) was a gap for both emitters; it is
  * written out of line as an anonymous class is, under a name of its own, made wherever it is made (in a lambda, a local
  * def, another local class, its own methods, an anonymous class extending it) with its enclosing instance and the
  * locals it reads, which a var among them shares boxed.
  *
  * The program (src/test/resources/local-lazy-classes) runs on the JVM, and its Roku channel in brs-engine (`brs-cli`,
  * named by EVERYUI_BRS_CLI or found on the PATH): every line must be the JVM's. Its Swift, emitted with no gap, is the
  * same decisions printed as Swift (the emitter is derived from the Roku one) and is run on a Mac by hand. */
class LocalLazyClassSpec extends AnyWordSpec with Matchers with BeforeAndAfterAll {
  private val dir = Files.createTempDirectory("everyui-local-lazy")

  override def afterAll(): Unit =
    Files.walk(dir).iterator().asScala.toList.reverse.foreach(Files.delete)

  private val classpath =
    (List(classOf[scala.Option[?]], classOf[scala.deriving.Mirror]).map(c =>
      Path.of(c.getProtectionDomain.getCodeSource.getLocation.toURI).toString) :+ System.getProperty("java.class.path"))
      .mkString(java.io.File.pathSeparator)

  private lazy val classes: Path = {
    val in = getClass.getResourceAsStream("/local-lazy-classes/LocalLazy.scala")
    val source = try new String(in.readAllBytes(), StandardCharsets.UTF_8) finally in.close()
    val src = Files.createDirectories(dir.resolve("src"))
    val file = Files.write(src.resolve("LocalLazy.scala"), source.getBytes(StandardCharsets.UTF_8)).toString
    val out = Files.createDirectories(dir.resolve("classes"))
    dotty.tools.dotc.Main.process(Array("-d", out.toString, "-Yretain-trees", "-classpath", classpath, file))
      .hasErrors shouldBe false
    out
  }

  private def emit(target: String): (Emitter, Path) = {
    val out = dir.resolve(s"out-$target")
    val emitter: Emitter =
      if (target == "swift") new SwiftEmitter(out, None, "locallazy") else new RokuEmitter(out, None, "locallazy")
    val tasty = Files.walk(classes).iterator().asScala.map(_.toString).filter(_.endsWith(".tasty")).toList.sorted
    TastyInspector.inspectAllTastyFiles(tasty, Nil, classpath.split(java.io.File.pathSeparator).toList)(emitter) shouldBe
      true
    emitter.writeOutput()
    (emitter, out)
  }

  private def llLines(output: String): List[String] =
    output.linesIterator.map(_.replace("\r", "")).filter(_.startsWith("LL ")).toList

  private lazy val jvm: List[String] = {
    val loader = new URLClassLoader(Array(classes.toUri.toURL), getClass.getClassLoader)
    val bytes = new ByteArrayOutputStream()
    Console.withOut(new PrintStream(bytes, true, StandardCharsets.UTF_8)) {
      loader.loadClass("probe3.LocalLazy").getMethod("run").invoke(null)
    }
    llLines(bytes.toString(StandardCharsets.UTF_8))
  }

  private def brsCli: Option[String] =
    sys.env.get("EVERYUI_BRS_CLI").filter(p => Files.isExecutable(Paths.get(p))).orElse {
      sys.env.getOrElse("PATH", "").split(java.io.File.pathSeparator).map(Paths.get(_, "brs-cli"))
        .find(Files.isExecutable(_)).map(_.toString)
    }

  /** The channel in `out`, zipped and run in brs-engine: its `LL` lines. */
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
    while (p.isAlive && System.nanoTime() < deadline && !text.linesIterator.exists(l => l.startsWith("LL done") ||
      l.contains("[error]")))
      p.waitFor(200, TimeUnit.MILLISECONDS)
    p.destroyForcibly().waitFor()
    withClue(text) {
      text should not include "[error]"
    }
    llLines(text)
  }

  private def read(out: Path, suffix: String): String =
    Files.walk(out).iterator().asScala.filter(_.toString.endsWith(suffix)).toList.sorted
      .map((p: Path) => new String(Files.readAllBytes(p), StandardCharsets.UTF_8)).mkString("\n")

  private lazy val roku = emit("roku")
  private lazy val swift = emit("swift")

  "A local lazy val and a named local class" should {
    "run on the JVM as Scala makes them" in {
      jvm shouldBe List(
        "LL lazy.never end",
        "LL lazy.twice 80 runs=1 before,k,between",
        "LL lazy.order 55/105 start,b5,a5",
        "LL lazy.closure 13/24/12 k4",
        "LL lazy.retry -1/200/200 tries=2",
        "LL lazy.lambda 101,102,103 base",
        "LL lazy.self 4",
        "LL class.basic 16/3/c10/2/107",
        "LL class.trait square1=2,square3=18",
        "LL class.extends p7:leaf7/p7/1",
        "LL class.nested 12114",
        "LL class.recursive 4/4",
        "LL class.returned 3",
        "LL class.holder 321",
        "LL class.match Tx,Oy,Tz",
        "LL lazy.class 10/10 made,k",
        "LL class.case 4/7/true/1-5/P(1,2)",
        "LL local.object 10 before,once",
        "LL done"
      )
    }
    "be emitted for a Roku and for Swift with no gap" in {
      roku._1.unsupported shouldBe Nil
      swift._1.unsupported shouldBe Nil
    }
    "run on a Roku as on the JVM" in {
      val cli = brsCli.getOrElse(cancel("brs-engine's brs-cli is not installed (EVERYUI_BRS_CLI or the PATH)"))
      runRoku(cli, roku._2) shouldBe jvm
    }
    "be written alike for a Roku and for Swift" in {
      val brs = read(roku._2, ".brs")
      val sw = read(swift._2, ".swift")
      // each local lazy val a box, read through RtLazy
      val rokuBoxes = """(?m)^\s*([A-Za-z_][A-Za-z0-9_]*) ?= ?\{ v: invalid, ?done: false, ?th: invalid \}$""".r
        .findAllMatchIn(brs).map(_.group(1)).toList.sorted
      val swiftBoxes = """(?m)^\s*([A-Za-z_][A-Za-z0-9_]*) = rtObj\(\["v": V\.vNull, "done": V\.vBool\(false\), "th": V\.vNull\]\)$""".r
        .findAllMatchIn(sw).map(_.group(1)).toList.sorted
      rokuBoxes.size shouldBe 11
      swiftBoxes shouldBe rokuBoxes
      // each named local class its own constructor, under a name of its own
      val rokuClasses = """(?m)^function ([A-Za-z0-9_]+)_new\(__outer""".r.findAllMatchIn(brs).map(_.group(1)).toList.sorted
      val swiftClasses = """(?m)^func ([A-Za-z0-9_]+)_new\(_ __outer""".r.findAllMatchIn(sw).map(_.group(1)).toList.sorted
      rokuClasses.filterNot(_.contains("_anon")).map(_.replaceAll("[0-9]+$", "").split('_').last) should contain allOf(
        "Counter", "Square", "Leaf", "Bumper", "Twice", "Maker", "Node", "Hit", "Adder", "Tagged", "Reader")
      swiftClasses shouldBe rokuClasses
    }
  }
}
