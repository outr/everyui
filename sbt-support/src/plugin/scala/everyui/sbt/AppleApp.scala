package everyui.sbt

import sbt.*

/** An Apple app (tvOS, iOS) from a compiled Scala 3 program: EveryUI's compiler over its TASTy writes it as Swift
  * (`App.swift`), and the files it is built with are put beside it — EveryUI's Swift runtime and launcher, the
  * Info.plist, the app's icons, images and fonts. The build itself is Xcode's toolchain's (swiftc and actool), on a
  * Mac: EveryUI's `tools/tvos-run.sh` is one.
  *
  * EveryUI's `tvos/emitSwift` calls it, and so does an app's build, from the sbt-everyui plugin. */
object AppleApp {
  /** Run the compiler (`compilerClasspath`: EveryUI's `compiler` project, or `everyuiCompiler` in an app) over
    * `classes`, and the `libraries` compiled through with it (`everyuiEmitLibraries`), resolving against `classpath`,
    * into a fresh `out`: the program as `App.swift`, `App2.swift` and on (the module's files, built together).
    * `sourceRoot` is where gaps are reported against.
    *
    * Anything the compiler cannot translate fails the build, each listed at its Scala source, as RokuChannel.emit's
    * does: a construct it has no Swift for, or a function the emitted Swift calls that the Swift runtime does not
    * define, which swiftc would otherwise refuse on the Mac. `allowGaps` (or `-Deveryui.allowGaps=true`) lets such an
    * app through, for a look at one in progress. */
  def emit(log: String => Unit, compilerClasspath: Seq[File], classes: File, classpath: Seq[File], libraries: Seq[File],
           out: File, sourceRoot: File,
           allowGaps: Boolean = sys.props.get("everyui.allowGaps").contains("true")): File = {
    val sep = java.io.File.pathSeparator
    IO.delete(out)
    IO.createDirectory(out)
    log(s"emitSwift: emitting Swift into $out")
    val rc = sys.process.Process(
      ToolJava.command(Seq("-cp", compilerClasspath.map(_.getAbsolutePath).mkString(sep), "everyui.compiler.Main", "--target=swift") ++
        (if (allowGaps) Nil else Seq("--strict")) ++
        libraries.map(f => s"--library=${f.getAbsolutePath}") ++
        Seq(classes.getAbsolutePath, classpath.map(_.getAbsolutePath).mkString(sep), out.getAbsolutePath,
          sourceRoot.getAbsolutePath, "App"))
    ).!
    if (rc == 3)
      sys.error("emitSwift: the compiler could not translate everything (listed above); " +
        "-Deveryui.allowGaps=true emits it anyway")
    if (rc != 0) sys.error(s"everyui.compiler.Main exited $rc")
    out
  }

  /** Complete an emitted app in `out`: the Swift `runtime` files (`ScalaRuntime.swift`, `UniversalRuntime.swift` and
    * the launcher, `main.swift`: EveryUI's `swift/`, or `everyuiSwiftRuntime` out of the everyui-tvos jar), the
    * `infoPlist` as `Info.plist`, the app's icons as `Assets.xcassets` if given, the images and fonts in `images` and
    * `fonts` (directories, later ones winning), and each of `files` at its path in the bundle, as RokuChannel.assemble
    * puts them in a package and an APK holds them in its assets: the app's translations (`l10n/app_en.arb`, which
    * `Strings` reads as `/l10n/app_en.arb`) and any other file it reads by its path (`Platform.readText`). A build
    * puts everything here but the Swift, the Info.plist and the icons into the app's bundle as it lies
    * (tools/tvos-run.sh).
    *
    * The runtime goes in with only what the program in `out` (the emitted Swift beside it) calls (`needed`): an app
    * that never asks where it is has no Core Location linked, and no purpose strings for it for the App Store to ask
    * for (NaboTV's ITMS-90683). */
  def assemble(out: File, runtime: Seq[File], infoPlist: File, assetCatalog: Option[File], images: Seq[File],
               fonts: Seq[File], files: Seq[(String, File)]): File = {
    val runtimeNames = runtime.map(_.getName).toSet
    val program = (out * "*.swift").get().filterNot(f => runtimeNames(f.getName)).map(f => IO.read(f)).mkString("\n")
    runtime.foreach(f => IO.write(out / f.getName, needed(IO.read(f), program)))
    IO.copyFile(infoPlist, out / "Info.plist")
    assetCatalog.foreach(c => IO.copyDirectory(c, out / "Assets.xcassets"))
    images.filter(_.isDirectory).foreach(d => IO.copyDirectory(d, out / "images"))
    fonts.foreach(d => (d * "*.ttf").get().foreach(f => IO.copyFile(f, out / "fonts" / f.getName)))
    files.foreach { case (path, f) => IO.copyFile(f, out / path) }
    out
  }

  /** `runtime` with each block between a line `// @needs <names>` and a line `// @end needs` kept where `program`
    * calls one of the names (a name is a prefix: `uiLocation` is any of `uiLocationAsk`, `uiLocationStatus`…) and
    * left out where it calls none; the marking lines themselves left out either way. */
  def needed(runtime: String, program: String): String = {
    val out = new StringBuilder
    var skipping = false
    runtime.linesWithSeparators.foreach { line =>
      val t = line.trim
      if (t.startsWith("// @needs ")) skipping = !t.stripPrefix("// @needs ").split(' ').filter(_.nonEmpty).exists(program.contains)
      else if (t == "// @end needs") skipping = false
      else if (!skipping) out ++= line
    }
    out.toString
  }

  /** The same with no files of the app's own: kept as it was, so a build compiled against an earlier sbt-everyui still
    * finds it. */
  def assemble(out: File, runtime: Seq[File], infoPlist: File, assetCatalog: Option[File], images: Seq[File],
               fonts: Seq[File]): File = assemble(out, runtime, infoPlist, assetCatalog, images, fonts, Nil)

  /** The files of the embeds an iPhone or iPad app has (`everyuiEmbedAssets`: everyui-monaco-tvos's Monaco,
    * everyui-terminal-tvos's xterm.js) put in `out`, each under its own directory (`everyui-monaco/<version>/`), which a
    * build copies into the bundle as it lies with the rest: an embed runs its guest from there (`Platform.embeds`), and
    * shows its fallback in an app without them. After `assemble`. A guest of the app's own goes in the same way, its
    * `EmbedSite`'s root beginning with a directory named `everyui-…`. An app with no embed has nothing in `files`, and
    * gets nothing. A build for an Apple TV, which has no web engine, leaves these directories out of its bundle. */
  def embeds(out: File, files: File): Seq[File] = {
    val found = Option(files.listFiles()).toSeq.flatten.filter(d => d.isDirectory && d.getName.startsWith("everyui-"))
    found.foreach(d => IO.copyDirectory(d, out / d.getName))
    found.map(d => out / d.getName)
  }

  /** Set the app's version in the Info.plist in `out` (after `assemble`), as `Platform.appVersionName` and
    * `appVersion` read it: CFBundleShortVersionString is the release's numbers (`2.0.0` of `2.0.0-SNAPSHOT`, three at
    * most, as the App Store takes them), and CFBundleVersion the build's number as the app's other platforms count them
    * (Android's versionCode), which a store upload has to raise; `code` 0 keeps the plist's own. */
  def version(out: File, release: String, code: Int = 0): File = {
    val numbers = release.takeWhile(c => c.isDigit || c == '.').split('.').filter(_.nonEmpty).take(3)
    val short = if (numbers.isEmpty) "1.0" else numbers.mkString(".")
    val plist = out / "Info.plist"
    val set = setKey(setKey(IO.read(plist), "CFBundleShortVersionString", short),
      "CFBundleVersion", if (code > 0) code.toString else "")
    IO.write(plist, set)
    plist
  }

  /** Why the app asks for what iOS asks the person about, in the words its prompt shows, by the Info.plist's keys:
    * `"NSMicrophoneUsageDescription" -> "To write what you say"`. Written in the Info.plist in `out` (after `assemble`),
    * in place of any it has; iOS ends an app that asks without one, and the App Store wants none an app has no use for. */
  def purposes(out: File, why: (String, String)*): File = {
    val plist = out / "Info.plist"
    val written = why.foldLeft(IO.read(plist)) { case (p, (key, words)) =>
      setKey(p, key, words.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;"))
    }
    IO.write(plist, written)
    plist
  }

  /** An Apple TV's screen laid out `units` tall, and as wide as that makes it: 540 is what every other TV has (960 by
    * 540), so a screen designed for one is the same size on all. Without it an Apple TV is laid out in its own points,
    * 1920 by 1080, everything half as large. Words, shapes, pictures and films are drawn at the screen's own pixels
    * either way, and `UiScale` multiplies it. Said in the Info.plist in `out` (EveryUITvHeight, after `assemble`), and
    * nothing to an iPhone or an iPad. */
  def tvHeight(out: File, units: Int = 540): File = {
    val plist = out / "Info.plist"
    IO.write(plist, setKey(IO.read(plist), "EveryUITvHeight", units.max(1).toString))
    plist
  }

  /** An app that opens several windows on an iPad (`Platform.openWindow`, `everyui.Window`), each a scene of UIKit's in
    * the one process: its Info.plist in `out` (after `assemble`) has the scene manifest iPadOS asks for
    * (UIApplicationSupportsMultipleScenes), for an iPad alone, and the type of activity its windows come back by. The
    * person can then open one too, from the Dock or the app's windows. What each holds is what the app gives
    * `Window.each`. Without it an iPad's app has one window; an iPhone's and an Apple TV's have one either way. */
  def windows(out: File): File = {
    val plist = out / "Info.plist"
    AppleWindows.infoPlist(IO.read(plist)) match {
      case Right(written) => IO.write(plist, written)
      case Left(why) => sys.error("AppleApp.windows: " + why)
    }
    plist
  }

  /** An app with push notifications on an iPhone or an iPad (`everyui.push.Push`): the Info.plist in `out` (after
    * `assemble`) says that a push may wake it in the background ("remote-notification" among its UIBackgroundModes), which
    * a close push, a data push and an app's own words for a sealed one need. `group` is the app group it shares with its
    * notification service extension, where it has one, and `badge` false keeps any count off the app's icon. The
    * entitlements are the signing's to give (CONSUMING.md). */
  def notices(out: File, group: Option[String] = None, badge: Boolean = true): File = {
    val plist = out / "Info.plist"
    IO.write(plist, AppleNotices.infoPlist(IO.read(plist), group, badge))
    plist
  }

  /** The app's notification service extension put in `out/extension`, for `tools/notice-extension.sh` (or an app's own
    * build) to compile on the Mac into the bundle's PlugIns: `files`, EveryUI's (`everyuiNoticeExtension`), with `opener`,
    * the app's own NoticeOpener.swift, in place of EveryUI's where it opens sealed pushes. Its Info.plist takes the app's
    * bundle id, versions and app group, so it is called after `version` and `notices`. */
  def noticeExtension(out: File, files: Seq[File], opener: Option[File] = None): File = {
    val dir = out / "extension"
    IO.delete(dir)
    files.filter(_.getName.endsWith(".swift")).foreach(f => IO.copyFile(f, dir / f.getName))
    opener.foreach(f => IO.copyFile(f, dir / "NoticeOpener.swift"))
    val template = files.find(_.getName == "Info.plist").getOrElse(sys.error("noticeExtension: no Info.plist among the files"))
    AppleNotices.extensionPlist(IO.read(template), IO.read(out / "Info.plist")) match {
      case Right(plist) => IO.write(dir / "Info.plist", plist)
      case Left(why) => sys.error("noticeExtension: " + why)
    }
    dir
  }

  // a string key's value replaced where the plist has the key, and the key added at the end of its dict where it has
  // not; "" leaves it as it is
  private def setKey(plist: String, key: String, value: String): String =
    if (value.isEmpty) plist
    else {
      val at = ("(<key>" + java.util.regex.Pattern.quote(key) + "</key>\\s*<string>)[^<]*(</string>)").r
      if (at.findFirstIn(plist).nonEmpty) at.replaceAllIn(plist, m => java.util.regex.Matcher.quoteReplacement(
        m.group(1) + value + m.group(2)))
      else {
        val end = plist.lastIndexOf("</dict>")
        plist.substring(0, end) + s"  <key>$key</key><string>$value</string>\n" + plist.substring(end)
      }
    }
}
