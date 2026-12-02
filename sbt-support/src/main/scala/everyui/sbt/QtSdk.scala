package everyui.sbt

import java.io.File
import java.net.URI
import java.net.http.{HttpClient, HttpRequest, HttpResponse}
import java.nio.channels.FileChannel
import java.nio.file.{Files, StandardCopyOption, StandardOpenOption}
import java.security.MessageDigest

/** The Qt a bundled app is built against and carries (QtBundle): the Qt Project's official open-source Linux binaries
  * (x86-64, built on RHEL 9), as its online installer takes them from download.qt.io, unmodified. EveryUI bundles the
  * current release and moves to each new one, Qt's minors and patches both, so Qt WebEngine's (Chromium's) security
  * fixes keep coming: `version`, which `latest` checks against download.qt.io.
  *
  * Fetched once a version into a cache (`<cache>/<version>/`): the installer's package lists (Updates.xml, in meta/),
  * each archive (archives/) checked against the SHA-1 Qt publishes beside it, and its SHA-256 recorded with its URL in
  * CHECKSUMS; then unpacked, in QtBundleImage's container, into gcc_64/, the prefix: headers, libraries, plugins, Qt
  * WebEngine's process and resources, pkg-config's files and the modules' SPDX documents (sbom/). Only the modules
  * asked for are fetched; one asked for later is added to the same prefix. */
object QtSdk {
  /** The Qt release EveryUI bundles: the current one, bumped with each Qt release. */
  val version: String = "6.12.1"

  val site: String = "https://download.qt.io"
  val repository: String = site + "/online/qtsdkrepository/linux_x64"

  /** The modules every bundle is built with: Qt's base (Core, Gui, Widgets, DBus, the xcb and offscreen platforms, the
    * IBus and compose input contexts, the portal's theme), Svg, Declarative (Qml and Quick, which Qt WebEngine and the
    * Quick renderer need), Wayland's platform, the image formats, Shader Tools (qsb, which the Quick renderer compiles
    * its shaders with; a build tool, never bundled) and ICU, which Qt's Core links. */
  val baseModules: Seq[String] = Seq("qtbase", "qtsvg", "qtdeclarative", "qtwayland", "icu", "qtimageformats",
    "qtshadertools")
  /** With embeds (Qt WebEngine): WebChannel and Positioning, which Qt WebEngine links, and Qt WebEngine. */
  val webModules: Seq[String] = Seq("qtwebchannel", "qtpositioning", "qtwebengine")
  /** With players, voice audio and PDFs: Qt Multimedia, with its FFmpeg, and Qt PDF (an extension of its own, built
    * from Qt WebEngine's sources: Chromium's PDFium). */
  val mediaModules: Seq[String] = Seq("qtmultimedia", "qtpdf")
  /** The modules published in an extension repository of their own (`extensions/<module>/<version>/<build>`). */
  val extensions: Set[String] = Set("qtwebengine", "qtpdf")

  def modules(web: Boolean, media: Boolean): Seq[String] =
    baseModules ++ (if (web) webModules else Nil) ++ (if (media) mediaModules else Nil)

  /** Qt's version as the repository writes it: 6.12.1 as 6121. */
  def compact(version: String): String = version.replace(".", "")

  /** The cache by default: $EVERYUI_QT_CACHE, else $XDG_CACHE_HOME/everyui/qt (~/.cache/everyui/qt). */
  def defaultCache: File = sys.env.get("EVERYUI_QT_CACHE").filter(_.nonEmpty).map(new File(_)).getOrElse {
    val base = sys.env.get("XDG_CACHE_HOME").filter(_.nonEmpty).map(new File(_))
      .getOrElse(new File(sys.props("user.home"), ".cache"))
    new File(base, "everyui/qt")
  }

  /** The prefix of `version` in `cache`, whether it is there yet or not. */
  def prefix(cache: File, version: String): File = new File(new File(cache, version), "gcc_64")

  /** pkg-config, as a command, over the bundled Qt at `prefix` and nothing else (Qt's .pc files name the prefix they
    * were built in, which this overrides). */
  def pkgConfig(prefix: File): Seq[String] =
    Seq("env", "PKG_CONFIG_LIBDIR=" + new File(prefix, "lib/pkgconfig").getAbsolutePath, "PKG_CONFIG_PATH=",
      "pkg-config", "--define-variable=prefix=" + prefix.getAbsolutePath)

  /** The newest Qt release on download.qt.io (official_releases/qt/), as 6.12.1. */
  def latest(): String = {
    def versions(url: String, pattern: String) =
      ("href=\"(" + pattern + ")/\"").r.findAllMatchIn(get(url)).map(_.group(1)).toSeq
    val minor = versions(site + "/official_releases/qt/", "6\\.\\d+").maxBy(numbers)
    versions(site + "/official_releases/qt/" + minor + "/", "6\\.\\d+\\.\\d+").maxBy(numbers)
  }

  /** The newest release (`latest`), logged beside `version`, the one a bundle carries: whether to move to it. */
  def newest(version: String, log: String => Unit): String = {
    val newest = latest()
    log(if (newest == version) "Qt " + newest + ", which the bundle carries, is the newest release"
      else "Qt " + newest + " is the newest release; the bundle carries " + version + ": everyuiQtVersion := \"" + newest +
        "\" moves to it (fcitx5-qt's plugin and the JVM edition's libraries are built again for it)")
    newest
  }

  private def numbers(version: String): (Int, Int, Int) = {
    val n = version.split('.').map(_.toInt) ++ Array(0, 0, 0)
    (n(0), n(1), n(2))
  }

  /** The archives of `modules` at `version`, from the installer's package lists (written into `meta`). */
  def archives(version: String, modules: Seq[String], meta: File): Seq[QtSdkArchive] = {
    val c = compact(version)
    meta.mkdirs()
    def list(url: String, name: String): String = {
      val text = get(url)
      Files.write(new File(meta, name).toPath, text.getBytes("UTF-8"))
      text
    }
    val desktop = repository + "/desktop/qt6_" + c + "/qt6_" + c
    val desktopList = list(desktop + "/Updates.xml", "Updates-desktop.xml")
    // an extension's own repository (Qt WebEngine's, Qt PDF's), under a directory of its build's (6121/61400/x86_64)
    val extension: Map[String, (String, String)] = modules.filter(extensions).map { module =>
      val base = repository + "/extensions/" + module + "/" + c + "/"
      val build = "href=\"(\\d+)/\"".r.findAllMatchIn(get(base)).map(_.group(1)).toSeq.sorted.lastOption
        .getOrElse(throw new IllegalStateException("QtSdk: no " + module + " build under " + base))
      val dir = base + build + "/x86_64"
      module -> (dir -> list(dir + "/Updates.xml", "Updates-" + module + ".xml"))
    }.toMap
    val core = Set("qtbase", "qtsvg", "qtdeclarative", "qtwayland", "qttranslations", "icu")
    modules.map { module =>
      val (dir, text, pkg) =
        if (extensions(module)) {
          val (d, t) = extension(module)
          (d, t, packages(t).map(_._1).find(n => n.startsWith("extensions." + module + ".") && n.endsWith(".linux_gcc_64") &&
            !n.contains("debug"))
            .getOrElse(throw new IllegalStateException("QtSdk: no " + module + " package for Linux in " + d)))
        }
        else if (core(module)) (desktop, desktopList, "qt.qt6." + c + ".linux_gcc_64")
        else (desktop, desktopList, "qt.qt6." + c + ".addons." + module + ".linux_gcc_64")
      val block = packages(text).find(_._1 == pkg).map(_._2)
        .getOrElse(throw new IllegalStateException("QtSdk: Qt " + version + " has no package " + pkg + " (" + dir + ")"))
      val pkgVersion = tag(block, "Version")
      val file = tag(block, "DownloadableArchives").split(',').map(_.trim)
        .find(a => a.startsWith(module + "-")).getOrElse(throw new IllegalStateException("QtSdk: package " + pkg +
          " has no archive of " + module))
      // where the installer unpacks it: the prefix, or its lib/ (ICU)
      val into = ("<Argument>@TargetDir@/[^<]*?/gcc_64(/[^<]*)?</Argument>\\s*<Argument>" + java.util.regex.Pattern.quote(file))
        .r.findFirstMatchIn(block).flatMap(m => Option(m.group(1))).map(_.stripPrefix("/")).getOrElse("")
      QtSdkArchive(module, pkg, pkgVersion, file, dir + "/" + pkg + "/" + pkgVersion + file, into)
    }
  }

  // each <PackageUpdate> of a package list, by its name
  private def packages(text: String): Seq[(String, String)] =
    "(?s)<PackageUpdate>(.*?)</PackageUpdate>".r.findAllMatchIn(text).map(_.group(1)).map(b => tag(b, "Name") -> b).toSeq

  private def tag(block: String, name: String): String =
    ("(?s)<" + name + ">(.*?)</" + name + ">").r.findFirstMatchIn(block).map(_.group(1).trim).getOrElse("")

  /** Qt `version` with `modules` in `cache`, fetched and unpacked unless it is there: its prefix. */
  def fetch(cache: File, version: String, modules: Seq[String], log: String => Unit): File = synchronized {
    val root = new File(cache, version)
    root.mkdirs()
    // one build at a time a version (two builds fetch it at once; two tasks of one build wait on `synchronized`)
    val lock = FileChannel.open(new File(root, ".lock").toPath, StandardOpenOption.CREATE, StandardOpenOption.WRITE)
    try {
      val held = lock.lock()
      try fetchLocked(root, version, modules, log)
      finally held.release()
    } finally lock.close()
  }

  private def fetchLocked(root: File, version: String, modules: Seq[String], log: String => Unit): File = {
    val prefix = new File(root, "gcc_64")
    val stamps = new File(root, "unpacked")
    if (modules.forall(m => new File(stamps, m).isFile)) return prefix
    val archives = this.archives(version, modules, new File(root, "meta"))
    val dir = new File(root, "archives")
    dir.mkdirs()
    val sums = new File(root, "CHECKSUMS")
    val known = if (sums.isFile) Files.readAllLines(sums.toPath).toArray.map(_.toString).toSeq else Nil
    val fetched = archives.map { a =>
      val to = new File(dir, a.file)
      val sha1 = get(a.url + ".sha1").trim.split("\\s+").head.toLowerCase
      if (!(to.isFile && digest(to, "SHA-1") == sha1)) {
        log("QtSdk: fetching " + a.url)
        download(a.url, to)
        val got = digest(to, "SHA-1")
        if (got != sha1) {
          to.delete()
          throw new IllegalStateException("QtSdk: " + a.url + " has SHA-1 " + got + ", where Qt publishes " + sha1)
        }
      }
      val line = digest(to, "SHA-256") + "  " + sha1 + "  " + to.length() + "  " + a.file + "  " + a.url
      a -> line
    }
    val lines = (known.filterNot(l => fetched.exists(f => l.contains("  " + f._1.file + "  "))) ++ fetched.map(_._2)).sorted
    Files.write(sums.toPath, (lines.mkString("\n") + "\n").getBytes("UTF-8"))
    // unpacked in the container (bsdtar keeps the links between a library's names), each once
    val todo = fetched.map(_._1).filterNot(a => new File(stamps, a.module).isFile)
    if (todo.nonEmpty) {
      prefix.mkdirs()
      stamps.mkdirs()
      QtBundleImage.withContainer(root, Seq(dir), Seq(prefix), Map.empty, log) { shell =>
        todo.foreach { a =>
          log("QtSdk: unpacking " + a.file)
          val into = if (a.into.isEmpty) prefix else new File(prefix, a.into)
          into.mkdirs()
          QtBundleImage.run(shell, Seq("bsdtar", "-xf", new File(dir, a.file).getAbsolutePath, "-C", into.getAbsolutePath))
          Files.write(new File(stamps, a.module).toPath, (a.pkg + " " + a.pkgVersion + " " + a.file + "\n").getBytes("UTF-8"))
        }
      }
    }
    prefix
  }

  /** What Qt's CHECKSUMS in `cache` says of `version`'s archives: SHA-256, SHA-1, size, file and URL, a line each. */
  def checksums(cache: File, version: String): Seq[String] = {
    val f = new File(new File(cache, version), "CHECKSUMS")
    if (f.isFile) Files.readAllLines(f.toPath).toArray.map(_.toString).toSeq.filter(_.nonEmpty) else Nil
  }

  private lazy val client = HttpClient.newBuilder().followRedirects(HttpClient.Redirect.NORMAL).build()

  /** `url`'s body as text; throws where it does not answer 200. */
  def get(url: String): String = {
    val response = client.send(HttpRequest.newBuilder(URI.create(url)).build(), HttpResponse.BodyHandlers.ofString())
    if (response.statusCode != 200) throw new IllegalStateException("QtSdk: " + url + " answered " + response.statusCode)
    response.body
  }

  /** `url` written to `to`, beside it first and moved into place. */
  def download(url: String, to: File): Unit = {
    to.getParentFile.mkdirs()
    val part = new File(to.getPath + ".part")
    try {
      val response = client.send(HttpRequest.newBuilder(URI.create(url)).build(), HttpResponse.BodyHandlers.ofFile(part.toPath))
      if (response.statusCode != 200) throw new IllegalStateException("QtSdk: " + url + " answered " + response.statusCode)
      Files.move(part.toPath, to.toPath, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
    } finally part.delete()
  }

  /** `file`'s digest by `algorithm` (SHA-1, SHA-256), in hex. */
  def digest(file: File, algorithm: String): String = {
    val md = MessageDigest.getInstance(algorithm)
    val in = Files.newInputStream(file.toPath)
    try {
      val buffer = new Array[Byte](1 << 16)
      var n = in.read(buffer)
      while (n > 0) {
        md.update(buffer, 0, n)
        n = in.read(buffer)
      }
    } finally in.close()
    md.digest().map(b => f"${b & 0xff}%02x").mkString
  }
}
