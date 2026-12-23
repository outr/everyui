import sbt.*

import scala.sys.process.*

/** The checks a change needs, in one sbt run (`sbt landing`, `sbt releaseCheck`).
  *
  * `landing [base]` is the landing tier: every project compiled with its specs (`Test/compile`, which a shared cache
  * mostly restores), then the checks of what the change touches, read from `git diff --name-only` against `base`
  * (by default where HEAD left origin/master) and the tree's uncommitted and untracked files. A path no rule knows,
  * the build's own files among them, asks for every check but the release's own (the R8 APK, the API check, the
  * published artifacts and the galleries' links).
  *
  * `releaseCheck` is the full tier: everything, every spec run whatever a cache holds (`testFull`), and every
  * release-only check. A release runs it, in a fresh clone, before publishing.
  *
  * Wherever the Roku channel is emitted, it is also run (`roku/demoCheck`: its demos in brs-engine,
  * project/RokuDemos.scala), which a strict emit and the lint cannot stand in for. */
object Landing {
  /** Each change of the shared layer reaches every backend: the specs of the three that run on this machine, and the
    * build of the others. */
  val core: Seq[String] = Seq("desktop/testFull", "qt/testFull", "qtJvm/testFull", "qt/rasterTest", "qtJvm/rasterTest",
    "web/fastLinkJS", "android/compile", "roku/demoCheck", "tvos/emitSwift", "memory/memoryCheck", "switchPage/switchCheck",
    "callPage/callCheck", "richPage/richCheck", "voicePage/microphoneCheck")

  /** The Qt specs drawn by raster, the fallback (`testFull` draws them with quick, the default renderer). */
  val qtRaster: Seq[String] = Seq("qt/rasterTest", "qtJvm/rasterTest")

  /** The Qt checks that draw: what a change of the Qt backend asks for besides its specs. */
  val qtDrawn: Seq[String] = Seq("qt/qtSmoke", "qtJvm/qtSmoke", "qt/scaledTest", "qtJvm/scaledTest", "qt/quickTest",
    "qtJvm/quickTest")

  /** What only a release, or a change of its own, needs: the shrunk APK, the API check, the published artifacts and
    * the galleries' native links. */
  val releaseOnly: Seq[String] = Seq("android/packageApk", "androidPublished/androidApiCheck") ++
    Seq("qtPublished", "qtWebPublished", "qtMediaPublished", "qtJvmPublished", "qtJvmWebPublished", "qtJvmMediaPublished",
      "qtJvmNativesPublished", "monacoQtPublished", "terminalQtPublished", "monacoQtJvmPublished", "terminalQtJvmPublished")
      .map(_ + "/packagedArtifacts") ++
    Seq("monacoQt/nativeLink", "terminalQt/nativeLink")

  /** Every check but the release's own, for a change whose reach no rule knows. */
  val everything: Seq[String] = core ++ Seq("seo/testFull", "compiler/testFull", "terminalDemo/groundCheck") ++ qtDrawn

  /** A path's checks: the first rule whose prefix it has. `None` for a path that needs none (words for people). */
  val rules: Seq[(String, Seq[String])] = Seq(
    "shared/" -> core, "app/" -> core, "reactive/" -> core, "network/" -> core, "assets/" -> core,
    "desktop/" -> (Seq("desktop/testFull", "qt/testFull", "qtJvm/testFull") ++ qtRaster),
    "web/" -> Seq("web/fastLinkJS", "memory/memoryCheck", "switchPage/switchCheck", "callPage/callCheck", "richPage/richCheck",
      "voicePage/microphoneCheck", "desktop/testFull"),
    "memory/" -> Seq("memory/memoryCheck", "desktop/testFull"),
    "tools/memory-baseline-web.md" -> Seq("memory/memoryCheck"),
    "tools/memory-baseline-desktop.md" -> Seq("desktop/testFull"),
    "android/" -> Seq("android/packageApk", "desktop/testFull"),
    "published/android/" -> Seq("androidPublished/androidApiCheck"),
    "published/qt" -> Seq("qtPublished/packagedArtifacts", "qtJvmPublished/packagedArtifacts"),
    "published/" -> Seq("Test/compile"),
    "qt/jvm/floor.Containerfile" -> Seq("qtJvmNatives/qtJvmLibraries", "qtJvm/testFull", "qtJvm/rasterTest"),
    "qt/" -> (Seq("qt/testFull", "qtJvm/testFull") ++ qtRaster ++ qtDrawn),
    "compiler/" -> Seq("compiler/testFull", "roku/demoCheck", "tvos/emitSwift"),
    "compiler-api/" -> Seq("roku/demoCheck", "tvos/emitSwift"),
    "swift/" -> Seq("compiler/testFull", "tvos/emitSwift"),
    "roku/" -> Seq("roku/demoCheck"),
    "tvos/" -> Seq("tvos/emitSwift"),
    "seo/" -> Seq("seo/testFull", "voicePage/microphoneCheck"),
    "monaco/" -> Seq("monacoDesktop/testFull", "monacoQt/nativeLink"),
    "terminal/" -> Seq("terminalDesktop/testFull", "terminalQt/nativeLink", "terminalDemo/groundCheck"),
    "sbt-support/" -> Seq("sbtEveryui/compile", "android/packageApk", "roku/demoCheck", "tvos/emitSwift", "web/fastLinkJS",
      "desktop/testFull", "qt/qtSmoke"),
    "webcheck/switch-page/" -> Seq("switchPage/switchCheck"),
    "webcheck/src/main/scala/everyui/webcheck/Switch" -> Seq("switchPage/switchCheck"),
    "webcheck/call-page/" -> Seq("callPage/callCheck"),
    "webcheck/src/main/scala/everyui/webcheck/Call" -> Seq("callPage/callCheck"),
    "webcheck/src/main/scala/everyui/webcheck/Dialog" -> Seq("callPage/callCheck"),
    "webcheck/src/main/scala/everyui/webcheck/TimeWheel" -> Seq("callPage/callCheck"),
    "webcheck/rich-page/" -> Seq("richPage/richCheck"),
    "webcheck/src/main/scala/everyui/webcheck/Rich" -> Seq("richPage/richCheck"),
    "webcheck/voice-page/" -> Seq("voicePage/microphoneCheck"),
    "webcheck/src/main/scala/everyui/webcheck/Microphone" -> Seq("voicePage/microphoneCheck"),
    "webcheck/src/main/scala/everyui/webcheck/TerminalGround" -> Seq("terminalDemo/groundCheck"),
    "server/" -> Nil, "checks/" -> Nil, "webcheck/" -> Nil, "work/" -> Nil, "bugs/" -> Nil)

  /** The checks for `paths`, in the order `everything` and `releaseOnly` give them, each once. */
  def checks(paths: Seq[String]): Seq[String] = {
    val asked = paths.flatMap { p =>
      if (p.endsWith(".md") && !p.startsWith("tools/memory-baseline")) Nil
      else rules.find(r => p.startsWith(r._1)).map(_._2).getOrElse(everything)
    }.toSet
    (everything ++ releaseOnly ++ asked.toSeq.sorted).distinct.filter(asked)
  }

  /** The paths changed since `base` (where HEAD left origin/master by default), and those not yet committed. */
  def changed(root: File, base: Option[String]): Seq[String] = {
    def git(args: String*): Seq[String] = Process("git" +: args, root).lineStream_!.toList
    val from = base.getOrElse(git("merge-base", "HEAD", "origin/master").headOption.getOrElse("HEAD"))
    (git("diff", "--name-only", from) ++ git("ls-files", "--others", "--exclude-standard")).distinct.sorted
  }

  val landing: Command = Command.args("landing", "<base>") { (state, args) =>
    val root = Project.extract(state).get(ThisBuild / Keys.baseDirectory)
    val paths = changed(root, args.headOption)
    val asked = checks(paths)
    state.log.info("landing: " + paths.size + " paths changed; Test/compile, then " +
      (if (asked.isEmpty) "nothing more" else asked.mkString(" ")))
    ("Test/compile" +: asked).toList ::: state
  }

  val releaseCheck: Command = Command.command("releaseCheck") { state =>
    (Seq("clean", "Test/compile", "testFull") ++ everything.filterNot(_.endsWith("/testFull")) ++ releaseOnly)
      .distinct.toList ::: state
  }
}
