package everyui.compiler

import org.scalatest.matchers.should.Matchers
import org.scalatest.wordspec.AnyWordSpec

/** The pass that calls a closure with its arguments themselves (SwiftClosures). That the program still does what it did is
  * reactify's suite run on the Mac (tools/swift-spike.sh). */
class SwiftClosuresSpec extends AnyWordSpec with Matchers {
  private def called(code: String): String = new SwiftClosures()(code)

  "SwiftClosures" should {
    "take a closure's first two arguments as they are, and those after them from the list" in {
      called("func closure3(_ env: V, _ args: V) throws -> V {\n  a = args[0]\n  b = args[1]\n  c = args[2]\n  return a\n}\n") shouldBe
        "func closure3(_ env: V, _ arg0: V, _ arg1: V, _ args: V) throws -> V {\n  a = arg0\n  b = arg1\n  c = args[2]\n" +
          "  return a\n}\n"
    }
    "leave a method's own `args` alone" in {
      val method = "func Main_run(_ args: V) throws -> V {\n  a = args[0]\n  return a\n}\n"
      called(method) shouldBe method
    }
    "hand over two arguments or fewer, and a list of them for more" in {
      called("  x = try RtInvoke(this[\"f\"], rtArr([]))\n") shouldBe "  x = try RtCall(this[\"f\"])\n"
      called("  x = try RtInvoke(f, rtArr([g(1, 2), V.vStr(\"a, )\")]))\n") shouldBe "  x = try RtCall(f, g(1, 2), V.vStr(\"a, )\"))\n"
      val three = "  x = try RtInvoke(f, rtArr([a, b, c]))\n"
      called(three) shouldBe three
    }
    "leave a list made elsewhere, or only begun with one, as it is" in {
      for (code <- List("  x = RtInvoke(f, all)\n", "  x = RtInvoke(f, rtArr([a]) + b)\n")) called(code) shouldBe code
    }
    "call one named by its own fields the same way, and those within its arguments" in {
      called("  x = try !(f[\"fn\"](f[\"env\"], rtArr([a, RtInvoke(g, rtArr([b]))]))).rtTrue\n") shouldBe
        "  x = try !(RtCall(f, a, RtCall(g, b))).rtTrue\n"
      called("  x = try f[\"fn\"](f[\"env\"], all)\n") shouldBe "  x = try RtInvoke(f, all)\n"
      val other = "  x = try f[\"fn\"](g[\"env\"], rtArr([a]))\n"
      called(other) shouldBe other
    }
  }
}
