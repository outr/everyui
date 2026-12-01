package everyui.sbt

import java.io.File
import java.nio.file.Files

/** fcitx5's input context for Qt 6 (fcitx5-qt's platforminputcontext plugin, libfcitx5platforminputcontextplugin.so),
  * which Qt does not ship: built from fcitx5-qt's release sources against exactly the bundled Qt (its headers, private
  * ones among them, and its CMake packages), in QtBundleImage's container, as the JVM edition's libraries are, and so
  * again for each Qt the bundle moves to. Its D-Bus proxies are compiled into it (BUILD_ONLY_PLUGIN), so it needs no
  * fcitx5 library of the system's, only the fcitx5 daemon on the session bus; where none runs, the plugin is never
  * chosen. Its run path is Qt's own plugins', $ORIGIN/../../lib, so it finds what it needs of Qt that is not yet loaded
  * (Qt's Wayland client, in a program on X11) in the bundle's lib/, whatever program loads it (java). */
object Fcitx5Qt {
  /** fcitx5-qt's release, its source archive, and that archive's SHA-256 as fetched for this release. */
  val version: String = "5.1.17"
  val url: String = "https://download.fcitx-im.org/fcitx5/fcitx5-qt/fcitx5-qt-" + version + ".tar.zst"
  val sha256: String = "47e5ca4b93489b60e3f51c464b06c15bc9c2447d83a224c6709e5333f7a1df8a"
  /** How it is configured (beside where the Qt is): the plugin alone, Qt 6's, no run path of CMake's (it would name
    * the build's Qt), and Qt's own plugins' set after (`runPath`). A change to these builds it again. */
  val options: Seq[String] = Seq("-G", "Ninja", "-DCMAKE_BUILD_TYPE=Release", "-DCMAKE_SKIP_RPATH=ON",
    "-DENABLE_QT4=OFF", "-DENABLE_QT5=OFF", "-DENABLE_QT6=ON", "-DBUILD_ONLY_PLUGIN=ON", "-DBUILD_TESTING=OFF")
  val runPath: String = "$ORIGIN/../../lib"
  /** The plugin's file, as Qt's platforminputcontexts/ holds it. */
  val plugin: String = "libfcitx5platforminputcontextplugin.so"

  /** The source archive, fetched into `cache`/fcitx5-qt unless it is there. */
  def source(cache: File, log: String => Unit): File = {
    val archive = new File(new File(new File(cache, "fcitx5-qt"), version), "fcitx5-qt-" + version + ".tar.zst")
    if (!(archive.isFile && QtSdk.digest(archive, "SHA-256") == sha256)) {
      log("Fcitx5Qt: fetching " + url)
      QtSdk.download(url, archive)
      val got = QtSdk.digest(archive, "SHA-256")
      if (got != sha256) {
        archive.delete()
        throw new IllegalStateException("Fcitx5Qt: " + url + " has SHA-256 " + got + ", not " + sha256)
      }
    }
    archive
  }

  /** The plugin built against the Qt at `prefix` (QtSdk's, of `qtVersion`), in `cache`/`qtVersion`/fcitx5-qt-<version>/,
    * unless it is there: its file, with its licences (LICENSES/) beside it. */
  def build(cache: File, qtVersion: String, prefix: File, log: String => Unit): File = {
    val work = new File(new File(cache, qtVersion), "fcitx5-qt-" + version)
    val out = new File(work, plugin)
    val stamp = new File(work, "options")
    val recipe = (options :+ runPath).mkString(" ")
    val current = stamp.isFile && new String(Files.readAllBytes(stamp.toPath), "UTF-8") == recipe
    if (out.isFile && current) return out
    out.delete()
    val archive = source(cache, log)
    val src = new File(work, "src")
    val build = new File(work, "build")
    QtFiles.delete(src)
    QtFiles.delete(build)
    log("Fcitx5Qt: building fcitx5-qt " + version + "'s Qt 6 plugin against Qt " + qtVersion)
    QtBundleImage.withContainer(work, Seq(archive.getParentFile, prefix), Seq(work), Map.empty, log) { shell =>
      def run(command: String*): String = QtBundleImage.run(shell, command)
      src.mkdirs()
      run("bsdtar", "-xf", archive.getAbsolutePath, "-C", src.getAbsolutePath)
      val tree = new File(src, "fcitx5-qt-" + version).getAbsolutePath
      run(Seq("cmake", "-S", tree, "-B", build.getAbsolutePath, "-DCMAKE_PREFIX_PATH=" + prefix.getAbsolutePath) ++ options*)
      run("nice", "-n", "19", "cmake", "--build", build.getAbsolutePath, "--target", "fcitx5platforminputcontextplugin-qt6")
      // Qt's own plugins' run path, so it finds Qt's libraries not yet loaded in the bundle's lib/, whatever loads it
      run("patchelf", "--set-rpath", runPath, new File(build, "qt6/platforminputcontext/" + plugin).getAbsolutePath)
    }
    val built = new File(build, "qt6/platforminputcontext/" + plugin)
    if (!built.isFile) throw new IllegalStateException("Fcitx5Qt: the build made no " + built)
    val licences = new File(work, "LICENSES")
    QtFiles.copy(new File(src, "fcitx5-qt-" + version + "/LICENSES"), licences)
    Files.copy(built.toPath, out.toPath)
    Files.write(stamp.toPath, recipe.getBytes("UTF-8"))
    QtFiles.delete(build)
    QtFiles.delete(src)
    out
  }

  /** The licence texts of the plugin built in `cache` for `qtVersion` (BSD-3-Clause, and LGPL-2.1-or-later for the
    * rest of fcitx5-qt). */
  def licences(cache: File, qtVersion: String): File =
    new File(new File(new File(cache, qtVersion), "fcitx5-qt-" + version), "LICENSES")
}
