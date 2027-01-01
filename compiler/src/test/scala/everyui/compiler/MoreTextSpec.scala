package everyui.compiler

import org.scalatest.BeforeAndAfterAll
import org.scalatest.matchers.should.Matchers
import org.scalatest.wordspec.AnyWordSpec

import java.nio.charset.StandardCharsets
import java.nio.file.{Files, Path}
import scala.jdk.CollectionConverters.*
import scala.tasty.inspector.TastyInspector

/** Text, numbers and bytes that the Swift runtime alone has (swift/runtime/TextRuntime.swift): regular expressions,
  * BigDecimal and BigInt, Random, Base64, byte streams and buffers, addresses. Each is written as the runtime's call, with no
  * gap; on a Roku each is a gap with its name and place, and the rest of the program is emitted. What both have runs in the
  * reactive-test suite (MoreText). */
class MoreTextSpec extends AnyWordSpec with Matchers with BeforeAndAfterAll {
  private val dir = Files.createTempDirectory("everyui-more-text")

  override def afterAll(): Unit = Files.walk(dir).iterator().asScala.toList.reverse.foreach(Files.delete)

  private val source =
    """package probe {
      |  import java.util.regex.{Matcher, Pattern}
      |  import scala.util.matching.Regex
      |  object Probe {
      |    val Day: Regex = "(\\d{4})-(\\d{2})(?:-(\\d{2}))?".r
      |    val Word: Regex = "\\w+".r.unanchored
      |    var said: String = "on 2026-12 and 2027-01-05"
      |    var out: String = ""
      |    def say(s: String): Unit = out = out + s
      |    def regexes(): Unit = {
      |      say(said.replaceAll("\\s+", " "))
      |      say(said.replaceFirst("(o)(n)", "$2$1"))
      |      say(Day.findFirstIn(said).getOrElse("-"))
      |      say(Day.findAllMatchIn(said).map(m => m.matched + m.group(1) + m.start + m.end(2)).toList.mkString(","))
      |      say(Day.findAllIn(said).toList.mkString(","))
      |      say(Day.replaceAllIn(said, m => Regex.quoteReplacement(m.group(2))))
      |      say(Day.replaceFirstIn(said, "$1"))
      |      if (Day.matches(said) || Word.matches(said)) say("whole")
      |      said match {
      |        case Day(year, month, day) => say(year + month + day)
      |        case _ => say("none")
      |      }
      |    }
      |    def matchers(): Unit = {
      |      val m = Pattern.compile("(" + Pattern.quote("20") + ")\\d+", Pattern.CASE_INSENSITIVE).matcher(said)
      |      while (m.find()) say(m.group(1) + m.start())
      |      say(m.reset().replaceAll(Matcher.quoteReplacement("$")))
      |    }
      |    def decimals(): Unit = {
      |      val a = BigDecimal("12.345")
      |      val b = a.setScale(2, BigDecimal.RoundingMode.HALF_UP)
      |      if (b > 1 && b.max(BigDecimal(2.5)) == b) say((b * 3 - a / 7).toString)
      |      say(b.bigDecimal.stripTrailingZeros.toPlainString)
      |      say(((BigInt(1) << 70) | 5).toString(36))
      |      say(f"${b.toDouble}%,.1f")
      |    }
      |    def bytes(): Unit = {
      |      val o = new java.io.ByteArrayOutputStream
      |      o.write(65)
      |      o.write("bc".getBytes("UTF-8"))
      |      say(java.util.Base64.getUrlEncoder.withoutPadding.encodeToString(o.toByteArray))
      |      say(new String(java.util.Base64.getDecoder.decode("QQ=="), "UTF-8"))
      |      val buffer = java.nio.ByteBuffer.allocate(8)
      |      buffer.putInt(7).putShort(3.toShort)
      |      buffer.flip()
      |      say(buffer.getInt().toString + buffer.remaining())
      |    }
      |    def addresses(): Unit = {
      |      val u = java.net.URI.create("https://everyui.com:8443/a%20b?q=1")
      |      say(u.getHost + u.getPort + u.getPath + u.getRawQuery)
      |      say(java.net.URLEncoder.encode("a b", "UTF-8") + java.net.URLDecoder.decode("a+b", "UTF-8"))
      |    }
      |    def randoms(): Unit = {
      |      val r = new scala.util.Random(7)
      |      say(r.nextInt(10).toString + r.nextDouble() + scala.util.Random.nextLong())
      |      say(scala.util.Random.alphanumeric.take(12).mkString)
      |    }
      |    def characters(): Unit =
      |      say(said.filterNot(c => Character.getType(c) == Character.FORMAT.toInt))
      |  }
      |}
      |@main def moreTextMain(): Unit = {
      |  probe.Probe.regexes()
      |  probe.Probe.matchers()
      |  probe.Probe.decimals()
      |  probe.Probe.bytes()
      |  probe.Probe.addresses()
      |  probe.Probe.randoms()
      |  probe.Probe.characters()
      |}
      |""".stripMargin

  private val classpath =
    (List(classOf[scala.Option[?]], classOf[scala.deriving.Mirror]).map(c =>
      Path.of(c.getProtectionDomain.getCodeSource.getLocation.toURI).toString) :+ System.getProperty("java.class.path"))
      .mkString(java.io.File.pathSeparator)

  private lazy val classes: Path = {
    val src = dir.resolve("probe.scala")
    Files.write(src, source.getBytes(StandardCharsets.UTF_8))
    val out = Files.createDirectories(dir.resolve("classes"))
    dotty.tools.dotc.Main.process(Array("-d", out.toString, "-Yretain-trees", "-classpath", classpath, src.toString))
      .hasErrors shouldBe false
    out
  }

  private def emitted(emitter: Emitter): Unit = {
    val tasty = Files.walk(classes).iterator().asScala.map(_.toString).filter(_.endsWith(".tasty")).toList.sorted
    TastyInspector.inspectAllTastyFiles(tasty, Nil, classpath.split(java.io.File.pathSeparator).toList)(emitter) shouldBe true
    emitter.writeOutput()
  }

  private lazy val swift: (Emitter, String) = {
    val out = dir.resolve("swift")
    val emitter = new SwiftEmitter(out, None, "text")
    emitted(emitter)
    (emitter, new String(Files.readAllBytes(out.resolve("App.swift")), StandardCharsets.UTF_8))
  }
  private def calls(names: String*): Unit = {
    val (_, code) = swift
    names.foreach(n => withClue(n) { code should include(n + "(") })
  }

  "Text, numbers and bytes on an Apple device" should {
    "leave no gap" in {
      swift._1.unsupported shouldBe Nil
    }
    "take regular expressions to the runtime's" in {
      calls("_strReplaceAll", "_regexFind", "_regexAllMatches", "_regexAll", "_regexReplace", "_regexIs", "_regexAnchored",
        "_matchGroup", "_matchStart", "_matchEnd", "_regexQuoteReplacement")
    }
    "match a Regex's pattern by its groups, never by a class's tag" in {
      calls("_regexCase", "_regexCaseGroup")
      swift._2 should not include "V.vStr(\"Regex\")"
    }
    "go through a text with a Matcher" in {
      calls("_regexFlags", "_matcher", "_matcherFind", "_matcherReset", "_matcherReplace", "_regexQuote")
      swift._2 should not include "_arrFind("
    }
    "keep a BigDecimal and a BigInt" in {
      calls("_dec", "_decSetScale", "_decCompare", "_decMax", "_decMul", "_decSub", "_decDiv", "_decStrip", "_decPlain",
        "_bigShift", "_bigOr", "_bigText", "_format")
      swift._2 should include("V.vStr(\"HALF_UP\")")
    }
    "write bytes, addresses and random numbers" in {
      calls("_bytesOut", "_bytesWrite", "_bytesTaken", "_base64Text", "_base64Bare", "_base64Decode", "_bufferOf", "_bufferPut",
        "_bufferFlip", "_bufferGet", "_bufferRemaining", "_uri", "_uriPart", "_uriPort", "_urlEncode", "_urlDecode",
        "_random", "_randomBelow", "_randomDouble", "_randomLong", "_randomAlphanumeric", "_chType")
    }
  }

  "The same on a Roku" should {
    "be gaps, each with its name, and none the end of the emit" in {
      val roku = new RokuEmitter(dir.resolve("roku"), None, "text")
      emitted(roku)
      val gaps = roku.unsupported.mkString("\n")
      List("replaceAll on java.lang.String", "find on java.util.regex.Matcher", "a Regex as a pattern", "encodeToString on")
        .foreach(g => gaps should include(g))
      Files.exists(dir.resolve("roku").resolve("components").resolve("App.brs")) shouldBe true
    }
  }

  "A format string" should {
    "say which conversions take an argument" in {
      RokuEmitter.conversions("%02x of %,d (%.1f%%)%n%-5s") shouldBe List("x", "d", "f", "s")
    }
  }
}
