package everyui

import org.scalatest.matchers.should.Matchers
import org.scalatest.wordspec.AnyWordSpec

/** The release EveryUI says it is at run time (`EveryUIRelease.version`, in its User-Agent) is the build's: its version
  * in build.sbt without `-SNAPSHOT`. A version bump changes both. */
class EveryUIReleaseSpec extends AnyWordSpec with Matchers {
  "EveryUIRelease.version" should {
    "be build.sbt's version without -SNAPSHOT" in {
      val build = Iterator.iterate(new java.io.File("").getAbsoluteFile)(_.getParentFile).takeWhile(_ != null)
        .map(d => new java.io.File(d, "build.sbt")).find(f => f.isFile && new String(java.nio.file.Files.readAllBytes(f.toPath),
          "UTF-8").contains("ThisBuild / version := ")).get
      val text = new String(java.nio.file.Files.readAllBytes(build.toPath), "UTF-8")
      val version = "ThisBuild / version := \"([^\"]+)\"".r.findFirstMatchIn(text).map(_.group(1)).get
      withClue("network/src/main/scala/everyui/EveryUIRelease.scala is to say " + version.stripSuffix("-SNAPSHOT") + ": ") {
        EveryUIRelease.version shouldBe version.stripSuffix("-SNAPSHOT")
      }
    }
  }
}
