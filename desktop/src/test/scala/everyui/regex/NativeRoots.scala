package everyui.regex

import java.io.File

/** The sources compiled for Scala Native (the Qt backend, everyui-qt and its modules, everyui-monaco-qt and
  * everyui-terminal-qt, the example and the specs run there), whose regular expressions run on Native's regex: the
  * same roots as build.sbt's `qtNative`, `qt`, `monacoQtPublished` and `terminalQtPublished`. */
object NativeRoots {
  /** The build's root, from wherever a spec runs (the build's root or a project's directory). */
  lazy val base: File = {
    var at = new File(".").getAbsoluteFile
    def root(d: File): Boolean = new File(d, "build.sbt").isFile && new File(d, "shared").isDirectory
    while (at != null && !root(at)) at = at.getParentFile
    if (at == null) sys.error("NativeRoots: no build.sbt with shared/ above " + new File(".").getAbsolutePath)
    at
  }

  /** The desktop's files compiled into the Qt backend unchanged (its tray and windows), and its specs run there. */
  private val desktopFiles = Seq("DBusConnection", "DBusMessage", "DBusPath", "DBusReader", "DBusSignature",
    "DBusStruct", "DBusVariant", "DBusWire", "DBusWriter", "SniTray", "TrayMenu", "TrayHost", "TrayScreen",
    "WaitingTray").map(n => "desktop/src/main/scala/everyui/tray/" + n + ".scala") ++
    Seq("Windows", "WindowBus", "WindowLock", "Relaunch")
      .map(n => "desktop/src/main/scala/everyui/window/" + n + ".scala") ++
    Seq("TrayDemo", "WindowsDemo").map(n => "app/desktop/src/main/scala/everyui/desktop/" + n + ".scala") ++
    Seq("app/PathHistorySpec", "app/PresenceSpec", "app/BusySpec", "log/RedactSpec", "log/AnsiParserSpec",
      "log/LogClassifierSpec", "trickplay/BifIndexSpec", "trickplay/Bifs", "event/FlingSpec", "regex/RegexLiteral",
      "regex/NativeRoots")
      .map(n => "desktop/src/test/scala/everyui/" + n + ".scala")

  private val directories = Seq("shared/src/main/scala", "network/src/main/scala", "network/qt", "network/files",
    "network/spice", "network/fabric", "qt", "monaco/src/main/scala", "terminal/src/main/scala",
    "app/src/main/scala", "app/full/src/main/scala", "app/protocol/src/main/scala", "app/qt/src/main/scala",
    "monaco/gallery/src/main/scala", "monaco/gallery/qt", "terminal/demo/src/main/scala", "terminal/demo/qt")

  /** Every root, those this checkout has. */
  def roots: Seq[File] = (directories ++ desktopFiles).map(new File(base, _)).filter(_.exists)

  /** Every regular expression written in them. */
  def literals: List[RegexLiteral] = RegexLiteral.in(roots, base)
}
