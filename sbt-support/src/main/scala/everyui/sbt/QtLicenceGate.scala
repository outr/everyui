package everyui.sbt

import java.io.File
import java.nio.file.Files

/** The Qt bundle's licence gate: what the bundle carries of Qt may be used under the LGPL (or a licence as free), or
  * the build fails. A Qt module under the GPL or Qt's commercial licence alone (Charts, Data Visualization, Graphs,
  * Virtual Keyboard, Quick 3D, Lottie, Quick Timeline, the Wayland compositor, ...) is never linked or carried; nor a
  * codec Qt WebEngine would build with only as "proprietary codecs", nor an FFmpeg built under the GPL or as
  * "nonfree".
  *
  * Each file the bundle takes from Qt is found in Qt's SPDX documents (QtSbom), by its place in Qt's prefix, and its
  * licence read as SPDX writes it; one under none that allows the LGPL's use fails the gate. A file the documents do
  * not list is one the gate knows (`known`: ICU, FFmpeg's libraries, Qt WebEngine's process and data, the QML modules'
  * own files) or it fails too.
  * Beside that, any file whose place names a module of `forbidden` fails, whatever the documents say. */
object QtLicenceGate {
  /** Qt's modules (and their QML and plugins) under the GPL or a commercial licence alone: a library, plugin or QML
    * module's file whose place has one of these in it is never bundled (a QML module's file by its directory, as
    * qml/QtQuick/Timeline/qmldir). */
  val forbidden: Seq[String] = Seq("Charts", "DataVisualization", "Graphs", "VirtualKeyboard", "virtualkeyboard",
    "Quick3D", "quick3d", "Lottie", "lottie", "QuickTimeline", "quicktimeline", "WaylandCompositor", "wayland-compositor",
    "waylandcompositor", "Coap", "Mqtt", "OpcUa", "Knx", "HttpServer", "QuickEffectMaker", "Insight", "Grpc", "Protobuf",
    "TestUtils", "TestLib", "QtQuick/Timeline", "QtWayland/Compositor")

  /** SPDX licences (or exceptions) that never allow the LGPL's use on their own. */
  private val closed: Set[String] = Set("GPL-2.0-only", "GPL-2.0-or-later", "GPL-3.0-only", "GPL-3.0-or-later",
    "AGPL-3.0-only", "AGPL-3.0-or-later", "LicenseRef-Qt-Commercial", "GPL-2.0", "GPL-3.0", "GPL-2.0+", "GPL-3.0+")
  /** Exceptions that make a GPL licence one an LGPL program may carry (a generated parser's, system headers'). */
  private val opening: Set[String] = Set("Bison-exception-2.2", "Linux-syscall-note", "Autoconf-exception-3.0",
    "GCC-exception-3.1")

  /** The QML modules' own files a guest under the quick renderer stands on (QtPackages.webQml: Qt Declarative's,
    * Qt Quick Controls', Qt Quick Dialogs', Qt.labs.folderlistmodel and Qt WebEngine's, all under Qt's LGPL), which
    * Qt's documents do not list (their plugins they do): each module's qmldir and type descriptions, its QML and
    * JavaScript, and its pictures, in it or in a directory of it that is no module of its own (a style's). */
  val qmlFiles: String = QtPackages.webQml.map(java.util.regex.Pattern.quote).mkString("qml/(?:", "|", ")") +
    "(?:/[^/]+)*/(?:qmldir|[^/]+\\.(?:qml|qmltypes|js|mjs|png|svg|webp))"

  /** What Qt's documents do not list, by its place in the prefix: ICU (Qt's own build of it, which Qt's Core links),
    * FFmpeg's libraries and Qt's stubs for what FFmpeg loads (Qt Multimedia), Qt WebEngine's process (its one source,
    * src/process/main.cpp, is under Qt's LGPL as qtwebengine's source document says; its document lists the build
    * system's default for a program) and its data (its resources and locales, Qt WebEngine's own). */
  val known: Seq[(String, String)] = Seq(
    "lib/libicu[a-z0-9]+\\.so[.0-9]*" -> "Unicode-DFS-2016",
    "lib/lib(avcodec|avformat|avutil|swresample|swscale)\\.so[.0-9]*" -> "LGPL-2.1-or-later",
    "lib/libQt6FFmpegStub-[a-z0-9-]+\\.so[.0-9]*" -> "LicenseRef-Qt-Commercial OR LGPL-3.0-only OR GPL-2.0-only OR GPL-3.0-only",
    "libexec/QtWebEngineProcess" -> "LicenseRef-Qt-Commercial OR LGPL-3.0-only OR GPL-2.0-only OR GPL-3.0-only",
    "resources/.*" -> "LicenseRef-Qt-Commercial OR LGPL-3.0-only OR GPL-2.0-only OR GPL-3.0-only",
    "translations/qtwebengine_locales/.*" -> "LicenseRef-Qt-Commercial OR LGPL-3.0-only OR GPL-2.0-only OR GPL-3.0-only",
    qmlFiles -> "LicenseRef-Qt-Commercial OR LGPL-3.0-only OR GPL-2.0-only OR GPL-3.0-only")

  /** Whether an SPDX expression allows the LGPL's use: one of its alternatives (OR) has nothing closed in it. */
  def open(expression: String): Boolean = {
    val tokens = expression.replace("(", " ( ").replace(")", " ) ").split("\\s+").toVector.filter(_.nonEmpty)
    var at = 0
    def peek = if (at < tokens.length) tokens(at) else ""
    def or(): Boolean = {
      var ok = and()
      while (peek == "OR") { at += 1; ok = and() || ok }
      ok
    }
    def and(): Boolean = {
      var ok = term()
      while (peek == "AND") { at += 1; ok = term() && ok }
      ok
    }
    def term(): Boolean =
      if (peek == "(") {
        at += 1
        val ok = or()
        at += 1
        ok
      } else {
        val id = peek
        at += 1
        if (peek == "WITH") {
          at += 2
          !closed(id) || opening(tokens(at - 1))
        } else id.nonEmpty && id != "NOASSERTION" && !closed(id)
      }
    tokens.nonEmpty && or()
  }

  /** The licence of a file at `path` in Qt's prefix: the documents', else `known`'s. */
  def licence(path: String, sboms: Seq[QtSbom]): Option[String] =
    sboms.iterator.flatMap(_.files.get(path)).nextOption().orElse(known.collectFirst { case (p, l) if path.matches(p) => l })

  /** What is wrong with carrying `taken` (each a file's place in the prefix `prefix`): a line a problem, none where the
    * gate passes. Also what Qt WebEngine and FFmpeg were built with, where they are taken. */
  def problems(prefix: File, taken: Seq[String]): Seq[String] = {
    val sboms = QtSbom.all(prefix)
    val named = taken.filter(p => forbidden.exists(m => p.contains(m)))
      .map(p => p + ": a module under the GPL or a commercial licence alone")
    val unlicensed = taken.flatMap { p =>
      licence(p, sboms) match {
        case None => Some(p + ": in no SPDX document of Qt's, and not a file the gate knows")
        case Some(l) if !open(l) => Some(p + ": " + l + ", which never allows the LGPL's use")
        case _ => None
      }
    }
    val webEngine = if (!taken.exists(_.contains("WebEngine"))) Nil else {
      val summary = new File(prefix, "config_qtwebengine.summary")
      val said = if (summary.isFile) new String(Files.readAllBytes(summary.toPath), "UTF-8") else ""
      if ("Proprietary Codecs \\.+ no".r.findFirstIn(said).isDefined) Nil
      else Seq("Qt WebEngine: its build summary (config_qtwebengine.summary) does not say \"Proprietary Codecs ... no\"")
    }
    val ffmpeg = taken.filter(_.matches("lib/libavcodec\\.so[.0-9]*")).flatMap { p =>
      val configuration = strings(new File(prefix, p)).find(_.contains("--prefix=")).getOrElse("")
      val bad = Seq("--enable-gpl", "--enable-nonfree", "--enable-libx264", "--enable-libx265",
        "--enable-libfdk-aac").filter(configuration.contains)
      val licence = strings(new File(prefix, p)).find(_.startsWith("libavcodec license: ")).getOrElse("")
      if (configuration.isEmpty) Seq(p + ": FFmpeg's configuration is not in it")
      else if (!licence.contains("LGPL")) Seq(p + ": FFmpeg says \"" + licence + "\", not the LGPL")
      else bad.map(b => p + ": FFmpeg built with " + b)
    }
    (named ++ unlicensed ++ webEngine ++ ffmpeg).distinct
  }

  /** The printable runs of eight characters or more in a file, as binutils' strings finds them. */
  def strings(file: File): Iterator[String] = {
    val bytes = Files.readAllBytes(file.toPath)
    val out = Vector.newBuilder[String]
    val sb = new StringBuilder
    bytes.foreach { b =>
      if (b >= 32 && b < 127) sb.append(b.toChar)
      else {
        if (sb.length >= 8) out += sb.toString
        sb.clear()
      }
    }
    out.result().iterator
  }
}
