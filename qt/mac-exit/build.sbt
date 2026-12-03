// The probe of the Qt layer's exit on macOS (QtMacExitCheck, `qt/macExitCheck`): a Scala Native program of Homebrew's Qt
// Widgets that stands in for the layer around the layer's own exit (everyui_exit.cpp, everyui_exit.h and everyui.h, put
// beside the probe's C++ as the check ships it), built on the Mac by tools/qt-mac-exit-check.sh. Linked twice: `probe`
// with the exit options EveryUIQtPlugin gives a Scala Native program on macOS (QtPackages.exitOptions, written by the
// check into project/Probe.scala with the build's Scala, Scala Native and sbt versions), and `unwrapped` without them,
// as a program linked before them was, to show what they change; each with the C++ library the plugin links on macOS
// (QtPackages.cppLibrary: libc++). `built` links both into built/.
import scala.sys.process.*

ThisBuild / scalaVersion := Probe.scala

// Qt Widgets' flags, from Homebrew's pkg-config
def qt(what: String): Seq[String] =
  Process(Seq("/opt/homebrew/bin/pkg-config", what, "Qt6Widgets")).!!.trim.split("\\s+").toSeq.filter(_.nonEmpty)

def probe(name: String, exitCpp: Seq[String], exitLink: Seq[String]): Project = Project(name, file(name))
  .enablePlugins(ScalaNativePlugin)
  .settings(
    Compile / unmanagedSourceDirectories := Seq((ThisBuild / baseDirectory).value / "src" / "main" / "scala"),
    Compile / unmanagedResourceDirectories := Seq((ThisBuild / baseDirectory).value / "src" / "main" / "resources"),
    nativeConfig ~= { c =>
      c.withCompileOptions(c.compileOptions ++ qt("--cflags"))
        .withCppOptions(c.cppOptions ++ Seq("-std=c++20", "-fPIC") ++ exitCpp)
        .withLinkingOptions(c.linkingOptions ++ qt("--libs") ++ exitLink)
    }
  )

lazy val wrapped = probe("probe", Probe.exitCpp, Probe.library ++ Probe.exitLink)
lazy val unwrapped = probe("unwrapped", Nil, Probe.library)

lazy val built = taskKey[Unit]("Both probes linked, into built/")

// (the build's own project compiles nothing: the sources are the probes')
lazy val root = project.in(file(".")).settings(
  Compile / unmanagedSourceDirectories := Nil,
  Compile / unmanagedResourceDirectories := Nil,
  built := {
    val conv = fileConverter.value
    val out = baseDirectory.value / "built"
    IO.createDirectory(out)
    for ((link, name) <- Seq((wrapped / Compile / nativeLink).value -> "everyui-exit-probe",
                             (unwrapped / Compile / nativeLink).value -> "everyui-exit-probe-unwrapped")) {
      val to = out / name
      IO.copyFile(conv.toPath(link).toFile, to)
      to.setExecutable(true)
    }
  }
)
