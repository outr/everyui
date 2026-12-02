package everyui.sbt

import scala.sys.process.*
import scala.util.Try

/** What an app on EveryUI's Qt backend (everyui-qt) compiles and links its C++ with, the system's own libraries by
  * their pkg-config names: Qt 6 (Widgets, which brings Gui and Core; Svg; Quick, which the quick renderer draws with;
  * Multimedia with `media`, for everyui-qt-media's players and voice audio; WebEngine with `web`, its widgets and its
  * Quick, for everyui-qt-web's embeds) and libcurl, which Spice's client runs over. Qt 6.4 or later (Ubuntu 24.04
  * LTS's is the oldest supported). EveryUIQtPlugin passes their flags to Scala Native's link, and checks they are
  * there before one, naming each that pkg-config does not find (`missing`, `problem`), and that Qt's qsb and rcc are
  * there to bake the quick renderer's shaders (QtShaders). */
object QtPackages {
  val qt: Seq[String] = Seq("Qt6Widgets", "Qt6Svg", "Qt6Quick") ++ dbus
  // and on Linux Qt D-Bus, which the layer answers a screen reader over beside Qt's own AT-SPI adaptor (everyui_qt_atspi.cpp)
  private def dbus: Seq[String] =
    if (sys.props.getOrElse("os.name", "").toLowerCase.contains("linux")) Seq("Qt6DBus") else Nil
  val multimedia: String = "Qt6Multimedia"
  val webEngine: String = "Qt6WebEngineWidgets"
  // and Qt WebEngine Quick, whose WebEngineView a guest is under the quick renderer (an item in the scene graph)
  val webEngineQuick: String = "Qt6WebEngineQuick"
  val web: Seq[String] = Seq(webEngine, webEngineQuick)
  val curl: String = "libcurl"
  /** The C++ layer's options: C++20, for a position-independent binary; and the C++ library it links. */
  val cppOptions: Seq[String] = Seq("-std=c++20", "-fPIC")
  val linkOptions: Seq[String] = Seq("-lstdc++")

  /** How pkg-config is run: the command and its first words. A build whose compiler is not the machine's own (clang++
    * in a container of an older distribution) runs the container's, so the flags are the ones that compiler can use. */
  val pkgConfig: Seq[String] = Seq("pkg-config")

  /** Every package a link needs, Qt's and libcurl. */
  def packages(web: Boolean, media: Boolean): Seq[String] =
    qt ++ (if (media) Seq(multimedia) else Nil) ++ (if (web) QtPackages.web else Nil) :+ curl

  /** pkg-config's flags for `packages` (`--cflags` or `--libs`), or none where it has none of them, so a build still
    * loads (and compiles, and publishes) on a machine without Qt; the check before a link says what is missing. */
  def flags(what: String, web: Boolean, media: Boolean, pkgConfig: Seq[String] = QtPackages.pkgConfig): Seq[String] =
    Try(Process(pkgConfig ++ Seq(what) ++ packages(web, media)).!!).toOption.toSeq.flatMap(words)

  /** The same, Qt's packages through `qt` (a bundled Qt's pkg-config, QtSdk.pkgConfig) and libcurl through `pkgConfig`
    * (the system's). */
  def flags(what: String, web: Boolean, media: Boolean, pkgConfig: Seq[String], qt: Seq[String]): Seq[String] =
    if (qt == pkgConfig) flags(what, web, media, pkgConfig)
    else of(what, packages(web, media).filterNot(_ == curl), qt) ++ of(what, Seq(curl), pkgConfig)

  /** pkg-config's flags for `names`, or none where it has none of them. */
  def of(what: String, names: Seq[String], pkgConfig: Seq[String]): Seq[String] =
    Try(Process(pkgConfig ++ Seq(what) ++ names).!!).toOption.toSeq.flatMap(words)

  /** pkg-config's output as its words. */
  def words(output: String): Seq[String] = output.trim.split("\\s+").toSeq.filter(_.nonEmpty)

  /** The packages of `packages(web, media)` that `exists` does not find. */
  def missing(web: Boolean, media: Boolean, exists: String => Boolean): Seq[String] = packages(web, media).filterNot(exists)

  /** What a build says where packages are missing: each of them, and what to install. */
  def problem(web: Boolean, media: Boolean, missing: Seq[String]): String =
    "The Qt backend links " + packages(web, media).mkString(", ") + " through pkg-config, which finds no " +
      missing.mkString(", ") + ": install their development packages (Qt 6.4 or later: base, Svg, Declarative (Quick)" +
      (if (media) ", Multimedia" else "") + (if (web) ", WebEngine" else "") + ", and libcurl)"

  /** A tool of Qt's (qsb, Shader Tools' shader compiler) in the bin/ of the Qt that `pkgConfig` finds (Qt6Core's
    * bindir: /usr/lib/qt6/bin on Arch, the bundled Qt's bin/), where it is there. */
  def tool(name: String, pkgConfig: Seq[String] = QtPackages.pkgConfig): Option[java.io.File] =
    Try(Process(pkgConfig ++ Seq("--variable=bindir", "Qt6Core")).!!.trim).toOption.filter(_.nonEmpty)
      .map(d => new java.io.File(d, name)).filter(_.canExecute)

  /** Whether pkg-config finds `name`. */
  def exists(name: String, pkgConfig: Seq[String] = QtPackages.pkgConfig): Boolean =
    Try(Process(pkgConfig ++ Seq("--exists", name)).! == 0).getOrElse(false)
}
