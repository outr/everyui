package everyui.sbt

import org.scalatest.matchers.should.Matchers
import org.scalatest.wordspec.AnyWordSpec

/** The tools the plugin runs in a java of their own (R8, L8, bundletool, EveryUI's compiler) are bounded: without a
  * -Xmx a JVM takes a quarter of the machine's memory, and R8 grew to 21.5 GB on a 124 GB machine. */
class ToolJavaSpec extends AnyWordSpec with Matchers {
  "A tool's java" should {
    "be bounded by default, and run with what a build or a call says instead" in {
      val was = sys.props.get("everyui.toolJavaOptions")
      try {
        sys.props.remove("everyui.toolJavaOptions")
        if (sys.env.get("EVERYUI_TOOL_JAVA_OPTIONS").isEmpty) ToolJava.options shouldBe ToolJava.defaults
        ToolJava.command(Seq("-cp", "d8.jar", "com.android.tools.r8.R8")).take(1) shouldBe Seq("java")
        sys.props("everyui.toolJavaOptions") = "  -Xmx4g   -XX:+UseSerialGC "
        ToolJava.options shouldBe Seq("-Xmx4g", "-XX:+UseSerialGC")
        ToolJava.command(Seq("-cp", "d8.jar", "R8")) shouldBe Seq("java", "-Xmx4g", "-XX:+UseSerialGC", "-cp", "d8.jar", "R8")
        ToolJava.command(Seq("-version"), Seq("-Xmx2g")) shouldBe Seq("java", "-Xmx2g", "-version")
      } finally {
        sys.props.remove("everyui.toolJavaOptions")
        was.foreach(v => sys.props("everyui.toolJavaOptions") = v)
      }
    }
    "give R8 four threads unless a build says otherwise" in {
      val was = sys.props.get("everyui.r8Threads")
      try {
        sys.props.remove("everyui.r8Threads")
        if (sys.env.get("EVERYUI_R8_THREADS").isEmpty) ToolJava.r8Threads shouldBe 4
        sys.props("everyui.r8Threads") = "12"
        ToolJava.r8Threads shouldBe 12
        sys.props("everyui.r8Threads") = "none"
        if (sys.env.get("EVERYUI_R8_THREADS").isEmpty) ToolJava.r8Threads shouldBe 4
      } finally {
        sys.props.remove("everyui.r8Threads")
        was.foreach(v => sys.props("everyui.r8Threads") = v)
      }
    }
  }
}
