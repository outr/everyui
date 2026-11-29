package everyui.sbt

import scala.sys.process.*
import scala.util.Try

/** What an app on EveryUI's Qt backend (everyui-qt) compiles and links its C++ with, the system's own libraries by
  * their pkg-config names: Qt 6 (Widgets, D-Bus, Multimedia, Svg, and WebEngine with `web`, for everyui-qt-web's
  * embeds) and libcurl, which Spice's client runs over. EveryUIQtPlugin passes their flags to Scala Native's link,
  * and checks they are there before one, naming each that pkg-config does not find (`missing`, `problem`). */
object QtPackages {
  val qt: Seq[String] = Seq("Qt6Widgets", "Qt6DBus", "Qt6Multimedia", "Qt6Svg")
  val webEngine: String = "Qt6WebEngineWidgets"
  val curl: String = "libcurl"
  /** The C++ layer's options: C++20, for a position-independent binary; and the C++ library it links. */
  val cppOptions: Seq[String] = Seq("-std=c++20", "-fPIC")
  val linkOptions: Seq[String] = Seq("-lstdc++")

  /** Every package a link needs, Qt's and libcurl. */
  def packages(web: Boolean): Seq[String] = qt ++ (if (web) Seq(webEngine) else Nil) :+ curl

  /** pkg-config's flags for `packages` (`--cflags` or `--libs`), or none where it has none of them, so a build still
    * loads (and compiles, and publishes) on a machine without Qt; the check before a link says what is missing. */
  def flags(what: String, web: Boolean): Seq[String] =
    Try(Process(Seq("pkg-config", what) ++ packages(web)).!!).toOption.toSeq.flatMap(words)

  /** pkg-config's output as its words. */
  def words(output: String): Seq[String] = output.trim.split("\\s+").toSeq.filter(_.nonEmpty)

  /** The packages of `packages(web)` that `exists` does not find. */
  def missing(web: Boolean, exists: String => Boolean): Seq[String] = packages(web).filterNot(exists)

  /** What a build says where packages are missing: each of them, and what to install. */
  def problem(web: Boolean, missing: Seq[String]): String =
    "The Qt backend links " + packages(web).mkString(", ") + " through pkg-config, which finds no " +
      missing.mkString(", ") + ": install their development packages (Qt 6 base, D-Bus, Multimedia, Svg" +
      (if (web) ", WebEngine" else "") + ", and libcurl)"

  /** Whether pkg-config finds `name`. */
  def exists(name: String): Boolean = Try(Process(Seq("pkg-config", "--exists", name)).! == 0).getOrElse(false)
}
