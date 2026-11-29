package everyui.sbt

import sbt.*
import sbt.Keys.*

import scala.scalanative.build.NativeConfig
import scala.scalanative.sbtplugin.ScalaNativePlugin
import scala.scalanative.sbtplugin.ScalaNativePlugin.autoImport.*

/** An EveryUI app on the Linux desktop's Qt backend (everyui-qt): a Scala Native project whose link compiles the
  * backend's C++ (in its jar) against the system's Qt 6 (6.4 or later) and libcurl, with their flags from pkg-config.
  * Enabled by a project, never by itself:
  *
  * {{{
  *   lazy val linux = project.enablePlugins(ScalaNativePlugin, EveryUIQtPlugin)
  *     .settings(libraryDependencies += "com.outr" %% "everyui-qt" % everyuiVersion.value)
  * }}}
  *
  * A link first checks pkg-config has each package (`everyuiQtCheck`, which names those it has not). It links Qt's
  * Widgets and Svg; with everyui-qt-media among the dependencies (`everyuiQtMedia`), for players and voice audio, Qt
  * Multimedia too; with everyui-qt-web (`everyuiQtWeb`), for embeds, Qt WebEngine, and it embeds the classpath's
  * resources in the binary (the guests' pages and scripts). An app with neither (a tray, a form) links no more than
  * Widgets, Gui, Core and Svg, and libcurl. */
object EveryUIQtPlugin extends AutoPlugin {
  override def requires: Plugins = ScalaNativePlugin && EveryUIPlugin
  override def trigger: PluginTrigger = noTrigger

  object autoImport {
    def QtPackages: everyui.sbt.QtPackages.type = everyui.sbt.QtPackages

    val everyuiQtWeb = settingKey[Boolean]("Link Qt WebEngine, for embeds (everyui-qt-web), and embed the classpath's resources in the binary: true where everyui-qt-web is among libraryDependencies, by default")
    val everyuiQtMedia = settingKey[Boolean]("Link Qt Multimedia, for players and voice audio (everyui-qt-media): true where everyui-qt-media is among libraryDependencies, by default")
    @transient val everyuiQtCheck = taskKey[Unit]("Check that pkg-config finds Qt 6 (Widgets and Svg, Multimedia with everyuiQtMedia, WebEngine with everyuiQtWeb) and libcurl, naming each it does not: run before every link")
  }
  import autoImport.*

  /** `c` with the Qt layer's C++ options and Qt's and libcurl's flags (Qt Multimedia's with `media`, WebEngine's with
    * `web`), and with `web` the classpath's resources embedded (everyui-qt-web's guests). */
  def config(c: NativeConfig, web: Boolean, media: Boolean): NativeConfig = {
    val embedded = if (web) c.withEmbedResources(true).withResourceIncludePatterns(Seq("**")) else c
    embedded.withCompileOptions(c.compileOptions ++ QtPackages.flags("--cflags", web, media))
      .withCppOptions(c.cppOptions ++ QtPackages.cppOptions)
      .withLinkingOptions(c.linkingOptions ++ QtPackages.flags("--libs", web, media) ++ QtPackages.linkOptions)
  }

  override def projectSettings: Seq[Setting[?]] = Seq(
    everyuiQtWeb := libraryDependencies.value.exists(_.name == "everyui-qt-web"),
    everyuiQtMedia := libraryDependencies.value.exists(_.name == "everyui-qt-media"),
    everyuiQtCheck := Def.uncached {
      val (web, media) = (everyuiQtWeb.value, everyuiQtMedia.value)
      val absent = QtPackages.missing(web, media, QtPackages.exists)
      // the problem alone, without a stack trace under it
      if (absent.nonEmpty) throw new sbt.internal.util.MessageOnlyException(QtPackages.problem(web, media, absent))
    },
    // a link (the app's, a spec's) says a missing library by name before a compiler error would; compiling and
    // publishing need none of them
    Compile / nativeLink := Def.uncached((Compile / nativeLink).dependsOn(everyuiQtCheck).value),
    Test / nativeLink := Def.uncached((Test / nativeLink).dependsOn(everyuiQtCheck).value),
    nativeConfig := config(nativeConfig.value, everyuiQtWeb.value, everyuiQtMedia.value)
  )
}
