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

/** Java's collections that change in place (java.util), and what a collection of Scala's own is taken for where its type says
  * less: the program runs on the JVM and, emitted, in brs-engine (`brs-cli`, named by EVERYUI_BRS_CLI or found on the
  * PATH), and its lines must be the same. The rest of the mutable collections, their builders and iterators are the
  * reactive suite's (MutableCollections.scala). */
class MutableCollectionsSpec extends AnyWordSpec with Matchers with BeforeAndAfterAll {
  private val dir = Files.createTempDirectory("everyui-mutable")

  override def afterAll(): Unit = Files.walk(dir).iterator().asScala.toList.reverse.foreach(Files.delete)

  private val source =
    """package probe {
      |  import scala.collection.mutable
      |  import scala.util.Try
      |  class Thing(val name: String)
      |  case class Pair(a: Int, b: Int)
      |  class Shelf(all: List[Int]) {
      |    def items: Iterable[Int] = new Iterable[Int] { def iterator: Iterator[Int] = all.iterator.map(_ + 1) }
      |  }
      |  object Probe {
      |    def say(name: String, f: () => String): Unit = println("MC " + name + " " + Try(f()).getOrElse("failed"))
      |    def total(xs: Iterable[Int]): Int = { var n = 0; val it = xs.iterator; while (it.hasNext) n = n + it.next(); n }
      |    def grown(m: mutable.Map[String, List[Int]], k: String, n: Int): Unit = m(k) = n :: m.getOrElse(k, Nil)
      |    def run(): Unit = {
      |      say("identity", () => {
      |        val m = new java.util.IdentityHashMap[Pair, String]()
      |        val one = Pair(1, 2)
      |        m.put(one, "one")
      |        val missed = Option(m.get(Pair(1, 2))).isEmpty
      |        m.put(Pair(1, 2), "two")
      |        val gone = Option(m.remove(one)).getOrElse("-")
      |        missed.toString + " " + gone + " " + m.size() + " " + Option(m.get(one)).isEmpty
      |      })
      |      say("identitySet", () => {
      |        val s = java.util.Collections.newSetFromMap(new java.util.IdentityHashMap[Thing, java.lang.Boolean]())
      |        val a = new Thing("a")
      |        val first = s.add(a)
      |        first.toString + s.add(a) + s.add(new Thing("a")) + s.remove(a) + s.remove(a) + s.size()
      |      })
      |      say("access", () => {
      |        val m = new java.util.LinkedHashMap[String, Int](16, 0.75f, true)
      |        m.put("a", 1); m.put("b", 2); m.put("c", 3)
      |        val b = m.get("a")
      |        val it = m.entrySet().iterator()
      |        var kept = 6
      |        while (kept > 3 && it.hasNext) { val e = it.next(); kept = kept - e.getValue; it.remove() }
      |        b.toString + " " + kept + " " + m.size()
      |      })
      |      say("oldest", () => {
      |        val keys = new java.util.LinkedHashSet[String]()
      |        for (k <- List("a", "b", "c")) keys.add(k)
      |        if (keys.size > 2) { val it = keys.iterator(); it.next(); it.remove() }
      |        keys.contains("a").toString + keys.contains("b") + keys.size
      |      })
      |      say("bits", () => {
      |        val b = new java.util.BitSet(8)
      |        b.set(0); b.set(1); b.set(3)
      |        b.nextClearBit(0).toString + b.nextClearBit(3) + b.get(3) + b.get(70)
      |      })
      |      say("iterable", () => total(new Shelf(List(1, 2)).items).toString + " " + total(mutable.ListBuffer(4, 5)) + " " + total(Set(6)))
      |      say("grown", () => {
      |        val m = mutable.Map.empty[String, List[Int]]
      |        for (n <- 1 to 4) grown(m, if (n % 2 == 0) "even" else "odd", n)
      |        m("even").mkString(",") + " " + m.toList.sortBy(_._1).map(_._2.size).mkString(",")
      |      })
      |      say("walked", () => {
      |        val m = mutable.LinkedHashMap("a" -> 1, "b" -> 2)
      |        var n = 0
      |        for ((k, v) <- m.toList) { n = n + v; m.remove(k) }
      |        n.toString + " " + m.isEmpty + " " + (for ((k, v) <- Map("x" -> 1, "y" -> 2) if v > 1) yield k -> v).size
      |      })
      |      say("nested", () => {
      |        val m = mutable.HashMap.empty[Int, mutable.Set[String]]
      |        for (w <- List("a", "bb", "cc", "bb")) m.getOrElseUpdate(w.length, mutable.Set.empty) += w
      |        m(2).size.toString + " " + m.values.map(_.size).sum + " " + m.get(3).isEmpty
      |      })
      |      say("copied", () => {
      |        val b = mutable.ArrayBuffer(3, 1, 2)
      |        val c = b.clone()
      |        val (few, many) = b.partition(_ < 2)
      |        b += 9
      |        c.mkString(",") + " " + few.size + many.size + " " + b.sorted.mkString(",") + " " + b.exists(_ == 9) + b.indexOf(9)
      |      })
      |      say("equal", () => (mutable.Map(1 -> 2) == mutable.Map(1 -> 2)).toString + (mutable.ListBuffer(1) == mutable.ListBuffer(2)))
      |      println("MC done")
      |    }
      |  }
      |}
      |@main def mutableMain(): Unit = probe.Probe.run()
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
  private lazy val probe: (Emitter, Path) = emitted("mutable", classes)

  private def said(output: String): List[String] =
    output.linesIterator.map(_.replace("\r", "")).filter(_.startsWith("MC ")).toList

  private lazy val jvm: List[String] = {
    val loader = new URLClassLoader(Array(classes.toUri.toURL), getClass.getClassLoader)
    val bytes = new ByteArrayOutputStream()
    Console.withOut(new PrintStream(bytes, true, StandardCharsets.UTF_8)) {
      loader.loadClass("probe.Probe").getMethod("run").invoke(null)
    }
    said(bytes.toString(StandardCharsets.UTF_8))
  }

  private def brsCli: Option[String] =
    sys.env.get("EVERYUI_BRS_CLI").filter(p => Files.isExecutable(Paths.get(p))).orElse {
      sys.env.getOrElse("PATH", "").split(java.io.File.pathSeparator).map(Paths.get(_, "brs-cli"))
        .find(Files.isExecutable(_)).map(_.toString)
    }

  /** The channel in `out`, zipped and run in brs-engine until it prints its last line or an error: its `MC` lines. */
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
      !text.linesIterator.exists(l => l.startsWith("MC done") || l.contains("[error]")))
      p.waitFor(200, TimeUnit.MILLISECONDS)
    p.destroyForcibly().waitFor()
    withClue(text) {
      text should not include "[error]"
    }
    said(text)
  }

  "Collections that change in place" should {
    "be emitted for an Apple device with no gap" in {
      val out = dir.resolve("mutable-swift")
      val swift = new SwiftEmitter(out, None, "mutable")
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
