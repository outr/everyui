import sbt.*
import sbt.Keys.*

import scala.scalanative.sbtplugin.ScalaNativePlugin.autoImport.nativeLink

import java.net.{URL, URLClassLoader}

/** What the full run before a release (tools/full/full.sh) needs of the build: its specs compiled and linked once, and
  * written down so that many processes run them at once with no sbt of their own. On in every project by itself.
  *
  *   - `fullExport <edition> <dir>`: the edition's specs (jvm, native, desktop, terminal) compiled, and in
  *     `<dir>/<edition>` how sbt would run them: `suites` (every spec there is, in sbt's order), `classpath`, `options`,
  *     `env`, `cwd`, `java`, and `binary` where they are Scala Native's; `ready` is written last;
  *   - `fullMark <name> <dir>`: a file saying the commands before it on sbt's line succeeded (sbt stops at the first
  *     that fails). */
object FullRunPlugin extends AutoPlugin {
  override def trigger: PluginTrigger = allRequirements

  override def globalSettings: Seq[Setting[?]] = Seq(commands ++= Seq(fullExport, fullMark))

  private val projects = Map("jvm" -> "qtJvm", "native" -> "qt", "desktop" -> "desktop", "terminal" -> "terminalDesktop")

  private def fullMark: Command = Command.args("fullMark", "<name> <dir>") { (state, args) =>
    val Seq(name, dir) = args: @unchecked
    IO.write(new File(dir, name + ".done"), "")
    state
  }

  private def fullExport: Command = Command.args("fullExport", "<edition> <dir>") { (state, args) =>
    val Seq(edition, to) = args: @unchecked
    val project = LocalProject(projects(edition))
    val dir = new File(to, edition)
    IO.delete(dir)
    IO.createDirectory(dir)
    val extracted = Project.extract(state)
    def lines(name: String, ls: Seq[String]): Unit = {
      ls.find(_.contains('\n')).foreach(l => sys.error("fullExport: a line break in " + name + ": " + l))
      IO.write(new File(dir, name), ls.map(_ + "\n").mkString)
    }
    def value[T](key: TaskKey[T]): T = extracted.runTask(key, state)._2
    val conv = extracted.get(project / fileConverter)
    val env = if (edition == "native") {
      lines("binary", Seq(conv.toPath(value(project / Test / nativeLink)).toAbsolutePath.toString))
      value(project / Test / test / envVars)
    } else {
      lines("classpath", value(project / Test / fullClasspath).map(e => conv.toPath(e.data).toAbsolutePath.toString))
      lines("options", value(project / Test / javaOptions))
      value(project / Test / envVars)
    }
    // (the display and the renderer are each run's own: tools/full/shard.sh gives them)
    val own = Set("DISPLAY", "EVERYUI_QT_SPEC_DISPLAY", "QT_QPA_PLATFORM", "EVERYUI_QT_RENDERER")
    lines("env", env.toSeq.filterNot(e => own(e._1)).sorted.map((k, v) => k + "=" + v))
    val every = value(project / Test / definedTests).map(_.name).distinct
    lines("suites", every)
    // the runs of them sbt makes, a line each, tabs between: its name, the renderer, QT_SCALE_FACTOR, and the file of its specs
    // (`test`; `rasterTest`, `scaledTest` and `quickTest`, as QtScaled has them)
    if (Set("jvm", "native")(edition)) {
      lines("suites-raster", QtScaled.rasterSpecs(every))
      lines("suites-scaled", QtScaled.specs.filter(every.contains))
      lines("suites-quick", QtScaled.quickSpecs.filter(every.contains))
      lines("runs", Seq("quick\tquick\t-\tsuites", "raster\traster\t1\tsuites-raster") ++
        QtScaled.scales.map(s => "scaled-" + s + "\traster\t" + s + "\tsuites-scaled") ++
        QtScaled.quickScales.map(s => "quick-" + s + "\tquick\t" + s + "\tsuites-quick"))
    } else lines("runs", Seq("test\ttest\t-\tsuites"))
    lines("java", Seq(sys.props("java.home") + "/bin/java"))
    // the build's own classes and all they stand on (Scala Native's adapter, sbt), for the runners of `project/`
    lines("build-classpath", loaded(getClass.getClassLoader).map(u => new File(u.toURI).getAbsolutePath).distinct)
    // and what a JVM edition's runner has beside the specs' class path: this build's classes and sbt's test interface
    lines("runner-classpath", Seq(getClass, classOf[_root_.sbt.testing.Framework])
      .map(c => new File(c.getProtectionDomain.getCodeSource.getLocation.toURI).getAbsolutePath))
    lines("ready", Nil)
    state
  }

  private def loaded(loader: ClassLoader): Seq[URL] = loader match {
    case null => Nil
    case u: URLClassLoader => u.getURLs.toSeq ++ loaded(u.getParent)
    case other => loaded(other.getParent)
  }
}
