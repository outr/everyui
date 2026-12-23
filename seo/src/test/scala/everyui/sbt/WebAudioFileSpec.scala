package everyui.sbt

import everyui.seo.{BundleFile, BundleManifest, BundlePolicy, BundlePolicyOptions, StrictPolicyOptions}
import org.scalatest.matchers.should.Matchers
import org.scalatest.wordspec.AnyWordSpec

import java.io.File
import java.nio.charset.StandardCharsets.UTF_8
import java.nio.file.Files

/** The microphone's capture worklet as a file of the bundle (everyui-audio/capture.js, everyui-web's): taken out with
  * the web guests, sealed and listed with the headers it needs, so that no policy EveryUI writes has to let a script
  * come from a `blob:`; and the copy of it a page not served over HTTP uses, the same text. */
class WebAudioFileSpec extends AnyWordSpec with Matchers {
  private val path = "everyui-audio/capture.js"
  // the build's root, found from where the tests run up
  private val root = Iterator.iterate(new File(sys.props("user.dir")).getAbsoluteFile)(_.getParentFile).takeWhile(_ != null)
    .find(d => new File(d, "web/src/main/resources/" + path).isFile).getOrElse(sys.error(path + " not found"))
  private val resources = new File(root, "web/src/main/resources")

  private def read(file: File): String = new String(Files.readAllBytes(file.toPath), UTF_8)

  "The capture worklet" should {
    "be a file of the sealed bundle, listed with its headers, under policies that take no script from a blob" in {
      val out = Files.createTempDirectory("web-audio").toFile
      Files.write(new File(out, "index.html").toPath,
        "<!doctype html><html><head></head><body><script src=\"main.js\"></script></body></html>".getBytes(UTF_8))
      Files.write(new File(out, "main.js").toPath, "1;".getBytes(UTF_8))
      ModuleFiles.guests(Seq(resources), out)
      WebBundle.seal(out, compress = false)
      val manifest = BundleManifest.read(out)
      val listed = manifest.files.find(_.path.endsWith("/" + path)).getOrElse(fail("the manifest lists no " + path))
      listed.path should startWith(WebBundle.assets + "/")
      listed.role shouldBe BundleFile.Script
      listed.immutable shouldBe true
      new File(out, listed.path).isFile shouldBe true
      // the page's meta names the directory, which is how the runtime finds the file under the base (WebAssets)
      read(new File(out, "index.html")) should include regex """name="everyui-assets"[^>]*data-dirs="[^"]*everyui-audio"""
      for (options <- Seq(BundlePolicyOptions(), BundlePolicyOptions(strict = Some(StrictPolicyOptions())))) {
        BundlePolicy.headers(manifest, listed.path, options) should contain("Content-Type" -> "text/javascript; charset=utf-8")
        val policy = BundlePolicy.pageHeaders(manifest, options).toMap.apply(BundlePolicy.ContentSecurityPolicy)
        policy.split(";").map(_.trim).find(_.startsWith("script-src ")) shouldBe Some("script-src 'self'")
      }
    }
    "be the same text in the runtime, for a page not served over HTTP" in {
      val source = read(new File(root, "web/src/main/scala/everyui/render/AudioAccess.scala"))
      val quotes = "\"" * 3
      val from = source.indexOf(quotes + "class EveryUICapture") + quotes.length
      val text = source.substring(from, source.indexOf(quotes, from)).stripMargin
      text shouldBe read(new File(resources, path))
    }
  }
}
