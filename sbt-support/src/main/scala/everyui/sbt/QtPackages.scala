package everyui.sbt

import scala.sys.process.*
import scala.util.Try

/** What an app on EveryUI's Qt backend (everyui-qt) compiles and links its C++ with, the system's own libraries by
  * their pkg-config names: Qt 6 (Widgets, which brings Gui and Core; Svg; Quick, which the quick renderer draws with;
  * Network, whose network information `Platform.online` follows; Multimedia and PDF with `media`, for everyui-qt-media's
  * players, voice audio and PDFs; WebEngine with `web`, its widgets and its Quick, for everyui-qt-web's embeds) and
  * libcurl, which Spice's client runs over. Qt 6.4 or later (Ubuntu 24.04 LTS's is the oldest supported).
  * EveryUIQtPlugin passes their flags to Scala Native's link, and checks they are there before one, naming each that
  * pkg-config does not find (`missing`, `problem`), and that Qt's qsb and rcc are there to bake the quick renderer's
  * shaders (QtShaders). */
object QtPackages {
  val qt: Seq[String] = Seq("Qt6Widgets", "Qt6Svg", "Qt6Quick", "Qt6Network") ++ dbus
  // and on Linux Qt D-Bus, which the layer answers a screen reader over beside Qt's own AT-SPI adaptor (everyui_qt_atspi.cpp)
  private def dbus: Seq[String] =
    if (sys.props.getOrElse("os.name", "").toLowerCase.contains("linux")) Seq("Qt6DBus") else Nil
  val multimedia: String = "Qt6Multimedia"
  // and Qt PDF, which everyui-qt-media draws a PdfView's pages with (everyui_qt_pdf.cpp): a library apart
  // (libeveryui_qt_pdf.so, QtPdfLibrary) opened by name as the first PdfView needs it, never linked into the program
  val pdf: String = "Qt6Pdf"
  val media: Seq[String] = Seq(multimedia, pdf)
  val webEngine: String = "Qt6WebEngineWidgets"
  // and Qt WebEngine Quick, whose WebEngineView a guest is under the quick renderer (an item in the scene graph)
  val webEngineQuick: String = "Qt6WebEngineQuick"
  // and Qt Quick Widgets, which Qt WebEngine's widgets stand on (Qt Declarative's): a view's picture is a QQuickWidget
  val quickWidgets: String = "Qt6QuickWidgets"
  val web: Seq[String] = Seq(webEngine, webEngineQuick, quickWidgets)
  val curl: String = "libcurl"
  /** The C++ layer's options: C++20, for a position-independent binary; and the C++ library it links (libstdc++, on
    * macOS libc++, Xcode's: Scala Native links with clang, not clang++). */
  val cppOptions: Seq[String] = Seq("-std=c++20", "-fPIC")
  def cppLibrary(os: String): Seq[String] = if (os.toLowerCase.contains("mac")) Seq("-lc++") else Seq("-lstdc++")
  /** The system's own libraries the layer's C++ calls besides Qt (everyui_secure.cpp, SecureKeys): macOS's Security
    * and CoreFoundation frameworks (the Keychain), Windows' crypt32 (DPAPI); none on Linux. */
  def systemLibraries(os: String): Seq[String] = {
    val name = os.toLowerCase
    if (name.contains("mac")) Seq("-framework", "Security", "-framework", "CoreFoundation")
    else if (name.contains("windows")) Seq("-lcrypt32")
    else Nil
  }
  val linkOptions: Seq[String] = cppLibrary(sys.props.getOrElse("os.name", "")) ++
    systemLibraries(sys.props.getOrElse("os.name", ""))
  /** A Scala Native program's own link (never a library's): every way it ends (C's `exit`, main's return) comes to the
    * layer first, so it lets Qt go before C's handlers run, Scala Native's shutdown hooks among them, which run after
    * every static Qt registered has gone (everyui_exit.cpp: "the program's exit on Scala Native"): the define the C++ is
    * compiled with, and the link's options, for the OS named `os`. On Linux `exit` and `main` wrapped (GNU ld's and
    * lld's --wrap); on macOS, whose linker has no --wrap, the layer defines `exit` itself and the program's entry is the
    * layer's `eui_entry`, which calls main; elsewhere neither. */
  def exitOptions(os: String): (Seq[String], Seq[String]) = {
    val name = os.toLowerCase
    if (name.contains("linux")) (Seq("-DEVERYUI_EXIT_WRAPPED"), Seq("-Wl,--wrap=exit", "-Wl,--wrap=main"))
    else if (name.contains("mac")) (Seq("-DEVERYUI_EXIT_WRAPPED"), Seq("-Wl,-e,_eui_entry"))
    else (Nil, Nil)
  }
  val exitCppOptions: Seq[String] = exitOptions(sys.props.getOrElse("os.name", ""))._1
  val exitLinkOptions: Seq[String] = exitOptions(sys.props.getOrElse("os.name", ""))._2

  /** How pkg-config is run: the command and its first words. A build whose compiler is not the machine's own (clang++
    * in a container of an older distribution) runs the container's, so the flags are the ones that compiler can use. */
  val pkgConfig: Seq[String] = Seq("pkg-config")

  /** Every package a link needs, Qt's and libcurl. */
  def packages(web: Boolean, media: Boolean): Seq[String] =
    qt ++ (if (media) QtPackages.media else Nil) ++ (if (web) QtPackages.web else Nil) :+ curl

  /** What a Scala Native program itself links of them: all but Qt PDF, which its own library links (QtPdfLibrary). */
  def linked(web: Boolean, media: Boolean): Seq[String] = packages(web, media).filterNot(_ == pdf)

  /** pkg-config's flags for what a program links (`linked`; `--cflags` or `--libs`), or none where it has none of them,
    * so a build still loads (and compiles, and publishes) on a machine without Qt; the check before a link says what is
    * missing. */
  def flags(what: String, web: Boolean, media: Boolean, pkgConfig: Seq[String] = QtPackages.pkgConfig): Seq[String] =
    Try(Process(pkgConfig ++ Seq(what) ++ linked(web, media)).!!).toOption.toSeq.flatMap(words)

  /** The same, Qt's packages through `qt` (a bundled Qt's pkg-config, QtSdk.pkgConfig) and libcurl through `pkgConfig`
    * (the system's). */
  def flags(what: String, web: Boolean, media: Boolean, pkgConfig: Seq[String], qt: Seq[String]): Seq[String] =
    if (qt == pkgConfig) flags(what, web, media, pkgConfig)
    else of(what, linked(web, media).filterNot(_ == curl), qt) ++ of(what, Seq(curl), pkgConfig)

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
      (if (media) ", Multimedia, PDF (WebEngine's qtpdf)" else "") + (if (web) ", WebEngine" else "") + ", and libcurl)"

  /** The QML modules a web guest stands on under the quick renderer, by their directories under a Qt's qml/: Qt
    * WebEngine Quick's WebEngineView and its delegates (QtWebEngine.ControlsDelegates: a page's tooltips, its
    * `alert`, `confirm` and `prompt`, its colour and file pickers; its `<select>` is Chromium's own popup window),
    * which import Qt Quick Controls (its Fusion style, Linux's, and Basic under it), Templates, Layouts and Dialogs
    * (with Qt.labs.folderlistmodel, its file dialog's), and what those depend on. An app with embeds bundles them
    * (QtBundle); on the plain path the system's must have them, which the check before a link says (`qmlMissing`). */
  val webQml: Seq[String] = Seq("QtQml", "QtQml/Models", "QtQml/WorkerScript", "QtQuick", "QtQuick/Window",
    "QtQuick/Shapes", "QtQuick/Layouts", "QtQuick/Templates", "QtQuick/Controls", "QtQuick/Controls/impl",
    "QtQuick/Controls/Basic", "QtQuick/Controls/Basic/impl", "QtQuick/Controls/Fusion", "QtQuick/Controls/Fusion/impl",
    "QtQuick/Dialogs", "QtQuick/Dialogs/quickimpl", "Qt/labs/folderlistmodel", "QtWebEngine",
    "QtWebEngine/ControlsDelegates")
  /** The distributions' packages that hold them where Qt is split up (Debian and Ubuntu; Fedora's and Arch's Qt
    * Declarative and Qt WebEngine hold them all). */
  val webQmlPackages: Seq[String] = Seq("qml6-module-qtqml-models", "qml6-module-qtqml-workerscript",
    "qml6-module-qtquick", "qml6-module-qtquick-window", "qml6-module-qtquick-shapes", "qml6-module-qtquick-layouts",
    "qml6-module-qtquick-templates", "qml6-module-qtquick-controls", "qml6-module-qtquick-dialogs",
    "qml6-module-qt-labs-folderlistmodel", "qml6-module-qtwebengine", "qml6-module-qtwebengine-controlsdelegates")

  /** Where the Qt that `pkgConfig` finds keeps its QML modules (qtpaths6's QT_INSTALL_QML, from Qt6Core's bindir). */
  def qmlDirectory(pkgConfig: Seq[String] = QtPackages.pkgConfig): Option[java.io.File] =
    Seq("qtpaths6", "qtpaths").flatMap(tool(_, pkgConfig)).headOption
      .flatMap(t => Try(Process(Seq(t.getPath, "--query", "QT_INSTALL_QML")).!!.trim).toOption)
      .filter(_.nonEmpty).map(new java.io.File(_)).filter(_.isDirectory)

  /** The modules of `webQml` that `qml` (a Qt's qml/) does not have. */
  def qmlMissing(qml: java.io.File): Seq[String] = webQml.filterNot(m => new java.io.File(qml, m + "/qmldir").isFile)

  /** What a build says where QML modules are missing: each of them, and what to install. */
  def qmlProblem(missing: Seq[String]): String =
    "The Qt backend's embeds under the quick renderer stand on QML modules of the system's Qt, which has no " +
      missing.map(_.replace('/', '.')).mkString(", ") + ": install them (Debian and Ubuntu: " +
      webQmlPackages.mkString(" ") + "; Fedora and Arch: Qt Declarative and Qt WebEngine)"

  /** A tool of Qt's (qsb, Shader Tools' shader compiler) in the bin/ of the Qt that `pkgConfig` finds (Qt6Core's
    * bindir: /usr/lib/qt6/bin on Arch, the bundled Qt's bin/), where it is there. */
  def tool(name: String, pkgConfig: Seq[String] = QtPackages.pkgConfig): Option[java.io.File] =
    Try(Process(pkgConfig ++ Seq("--variable=bindir", "Qt6Core")).!!.trim).toOption.filter(_.nonEmpty)
      .map(d => new java.io.File(d, name)).filter(_.canExecute)

  /** Whether pkg-config finds `name`. */
  def exists(name: String, pkgConfig: Seq[String] = QtPackages.pkgConfig): Boolean =
    Try(Process(pkgConfig ++ Seq("--exists", name)).! == 0).getOrElse(false)
}
