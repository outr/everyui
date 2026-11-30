package everyui.sbt

import scala.sys.process.*
import scala.util.Try

/** What an app on EveryUI's Qt backend (everyui-qt) compiles and links its C++ with, the system's own libraries by
  * their pkg-config names: Qt 6 (Widgets, which brings Gui and Core, and Svg; Multimedia with `media`, for
  * everyui-qt-media's players and voice audio; WebEngine with `web`, for everyui-qt-web's embeds) and libcurl, which
  * Spice's client runs over. Qt 6.4 or later (Ubuntu 24.04 LTS's is the oldest supported). EveryUIQtPlugin passes their
  * flags to Scala Native's link, and checks they are there before one, naming each that pkg-config does not find
  * (`missing`, `problem`). */
object QtPackages {
  val qt: Seq[String] = Seq("Qt6Widgets", "Qt6Svg")
  val multimedia: String = "Qt6Multimedia"
  val webEngine: String = "Qt6WebEngineWidgets"
  val curl: String = "libcurl"
  /** The C++ layer's options: C++20, for a position-independent binary; and the C++ library it links. */
  val cppOptions: Seq[String] = Seq("-std=c++20", "-fPIC")
  val linkOptions: Seq[String] = Seq("-lstdc++")

  /** How pkg-config is run: the command and its first words. A build whose compiler is not the machine's own (clang++
    * in a container of an older distribution) runs the container's, so the flags are the ones that compiler can use. */
  val pkgConfig: Seq[String] = Seq("pkg-config")

  /** Every package a link needs, Qt's and libcurl. */
  def packages(web: Boolean, media: Boolean): Seq[String] =
    qt ++ (if (media) Seq(multimedia) else Nil) ++ (if (web) Seq(webEngine) else Nil) :+ curl

  /** pkg-config's flags for `packages` (`--cflags` or `--libs`), or none where it has none of them, so a build still
    * loads (and compiles, and publishes) on a machine without Qt; the check before a link says what is missing. */
  def flags(what: String, web: Boolean, media: Boolean, pkgConfig: Seq[String] = QtPackages.pkgConfig): Seq[String] =
    Try(Process(pkgConfig ++ Seq(what) ++ packages(web, media)).!!).toOption.toSeq.flatMap(words)

  /** pkg-config's output as its words. */
  def words(output: String): Seq[String] = output.trim.split("\\s+").toSeq.filter(_.nonEmpty)

  /** The packages of `packages(web, media)` that `exists` does not find. */
  def missing(web: Boolean, media: Boolean, exists: String => Boolean): Seq[String] = packages(web, media).filterNot(exists)

  /** What a build says where packages are missing: each of them, and what to install. */
  def problem(web: Boolean, media: Boolean, missing: Seq[String]): String =
    "The Qt backend links " + packages(web, media).mkString(", ") + " through pkg-config, which finds no " +
      missing.mkString(", ") + ": install their development packages (Qt 6.4 or later: base, Svg" +
      (if (media) ", Multimedia" else "") + (if (web) ", WebEngine" else "") + ", and libcurl)"

  /** Whether pkg-config finds `name`. */
  def exists(name: String, pkgConfig: Seq[String] = QtPackages.pkgConfig): Boolean =
    Try(Process(pkgConfig ++ Seq("--exists", name)).! == 0).getOrElse(false)
}
