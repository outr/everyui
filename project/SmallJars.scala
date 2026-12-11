import sbt.*
import sbt.Keys.*
import sbt.plugins.JvmPlugin

/** What every published module's javadoc and sources jars hold, kept small: Maven Central limits what an organization
  * publishes in a month, and EveryUI's releases filled it (2026-12). Central asks for a javadoc jar and not for what is
  * in it, and the full Scaladoc, some 40 MB in each backend (each compiles the shared layer), was three fifths of a
  * release: it holds project/javadoc/README.md alone. A sources jar leaves out the libraries its main jar vendors
  * (`everyui-monaco/<version>`, `everyui-pdfjs/<version>` and the like) and the fonts, which are no source of EveryUI's. */
object SmallJars extends AutoPlugin {
  override def requires: Plugins = JvmPlugin
  override def trigger: PluginTrigger = allRequirements

  private val vendored = "everyui-(monaco|pdfjs|hls|livekit|terminal)/.*|everyui/fonts/.*"

  override def projectSettings: Seq[Setting[?]] = Seq(
    Compile / packageDoc / mappings := Def.uncached {
      val readme = (LocalRootProject / baseDirectory).value / "project" / "javadoc" / "README.md"
      Seq(fileConverter.value.toVirtualFile(readme.toPath) -> "README.md")
    },
    Compile / packageSrc / mappings ~= (_.filterNot(_._2.matches(vendored)))
  )
}
