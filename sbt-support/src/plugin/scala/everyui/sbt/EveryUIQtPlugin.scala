package everyui.sbt

import sbt.*
import sbt.Keys.*

import scala.scalanative.build.NativeConfig
import scala.scalanative.sbtplugin.ScalaNativePlugin
import scala.scalanative.sbtplugin.ScalaNativePlugin.autoImport.*

/** An EveryUI app on the Linux desktop's Qt backend (everyui-qt): a Scala Native project whose link compiles the
  * backend's C++ (in its jar, Qt's moc output with it) against the system's Qt 6 and libcurl, with their flags from
  * pkg-config. Enabled by a project, never by itself:
  *
  * {{{
  *   lazy val linux = project.enablePlugins(ScalaNativePlugin, EveryUIQtPlugin)
  *     .settings(libraryDependencies += "com.outr" %% "everyui-qt" % everyuiVersion.value)
  * }}}
  *
  * A link first checks pkg-config has each package (`everyuiQtCheck`, which names those it has not). With
  * everyui-qt-web among the dependencies (`everyuiQtWeb`), for embeds, it links Qt WebEngine too, and embeds the
  * classpath's resources in the binary (the guests' pages and scripts). */
object EveryUIQtPlugin extends AutoPlugin {
  override def requires: Plugins = ScalaNativePlugin && EveryUIPlugin
  override def trigger: PluginTrigger = noTrigger

  object autoImport {
    def QtPackages: everyui.sbt.QtPackages.type = everyui.sbt.QtPackages

    val everyuiQtWeb = settingKey[Boolean]("Link Qt WebEngine, for embeds (everyui-qt-web), and embed the classpath's resources in the binary: true where everyui-qt-web is among libraryDependencies, by default")
    @transient val everyuiQtCheck = taskKey[Unit]("Check that pkg-config finds Qt 6 (Widgets, D-Bus, Multimedia, Svg, and WebEngine with everyuiQtWeb) and libcurl, naming each it does not: run before every link")
  }
  import autoImport.*

  /** `c` with the Qt layer's C++ options and Qt's and libcurl's flags, and with `web` the classpath's resources
    * embedded (everyui-qt-web's guests). */
  def config(c: NativeConfig, web: Boolean): NativeConfig = {
    val embedded = if (web) c.withEmbedResources(true).withResourceIncludePatterns(Seq("**")) else c
    embedded.withCompileOptions(c.compileOptions ++ QtPackages.flags("--cflags", web))
      .withCppOptions(c.cppOptions ++ QtPackages.cppOptions)
      .withLinkingOptions(c.linkingOptions ++ QtPackages.flags("--libs", web) ++ QtPackages.linkOptions)
  }

  override def projectSettings: Seq[Setting[?]] = Seq(
    everyuiQtWeb := libraryDependencies.value.exists(_.name == "everyui-qt-web"),
    everyuiQtCheck := Def.uncached {
      val web = everyuiQtWeb.value
      val absent = QtPackages.missing(web, QtPackages.exists)
      // the problem alone, without a stack trace under it
      if (absent.nonEmpty) throw new sbt.internal.util.MessageOnlyException(QtPackages.problem(web, absent))
    },
    // a link (the app's, a spec's) says a missing library by name before a compiler error would; compiling and
    // publishing need none of them
    Compile / nativeLink := Def.uncached((Compile / nativeLink).dependsOn(everyuiQtCheck).value),
    Test / nativeLink := Def.uncached((Test / nativeLink).dependsOn(everyuiQtCheck).value),
    nativeConfig := config(nativeConfig.value, everyuiQtWeb.value)
  )
}
