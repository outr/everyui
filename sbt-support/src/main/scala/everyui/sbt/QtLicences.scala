package everyui.sbt

import java.io.File
import java.nio.file.Files

/** What a Qt bundle (QtBundle) carries for the LGPL and every other licence of what is in it: LICENSES/, with the text
  * of every licence named by the files it takes from Qt and by the third parties Qt's SPDX documents list for the
  * modules they are of (Chromium's, which Qt WebEngine is built from, among them), INDEX.txt (each file and its
  * licence), those documents themselves (LICENSES/sbom/), fcitx5-qt's and ICU's; and SOURCE.md, which says the exact
  * Qt, where its sources are (each module's release archive and the commit it was built from), the archives the
  * binaries came from with their checksums, how to put another build of a library in its place, and the written offer
  * of the sources. SPDX's own texts come from SPDX's license-list-data at `spdxTag`, fetched once into the cache. */
object QtLicences {
  val spdxTag: String = "v3.29.0"
  private val qtLgpl = "LicenseRef-Qt-Commercial OR LGPL-3.0-only OR GPL-2.0-only OR GPL-3.0-only"

  /** A licence's text: SPDX's for an identifier, fetched into `cache` unless it is there. */
  def spdxText(cache: File, id: String): Option[String] = {
    val f = new File(new File(new File(cache, "spdx"), spdxTag), id + ".txt")
    if (!f.isFile) {
      scala.util.Try(QtSdk.download("https://raw.githubusercontent.com/spdx/license-list-data/" + spdxTag + "/text/" +
        id + ".txt", f))
    }
    if (f.isFile) Some(new String(Files.readAllBytes(f.toPath), "UTF-8")) else None
  }

  /** LICENSES/ and SOURCE.md written into `bundle`, for `taken` (each a file's place in Qt's `prefix`, of Qt
    * `version`), with fcitx5-qt's plugin where `fcitx5`. `app` names the program, `contact` where its publisher takes a
    * request for the sources. */
  def write(bundle: File, cache: File, prefix: File, version: String, taken: Seq[String], fcitx5: Boolean, app: String,
            contact: String, log: String => Unit): Unit = {
    val dir = new File(bundle, "LICENSES")
    QtFiles.delete(dir)
    dir.mkdirs()
    val sboms = QtSbom.all(prefix)
    val ours = sboms.filter(s => taken.exists(s.files.contains))
    // (Qt PDF is built from Qt WebEngine's sources: Chromium's PDFium and what it takes of Chromium)
    val chromium = if (taken.exists(t => t.contains("WebEngine") || t.contains("Qt6Pdf"))) sboms.filter(_.name.contains("chromium"))
      else Nil
    val documents = (ours ++ chromium).distinct
    // the documents, as they are
    val sbomDir = new File(dir, "sbom")
    sbomDir.mkdirs()
    documents.foreach(d => Files.copy(d.document.toPath, new File(sbomDir, d.document.getName).toPath))
    // every licence named, and the texts of those SPDX has no identifier for
    val fileLicences = taken.map(p => p -> QtLicenceGate.licence(p, sboms).getOrElse("NOASSERTION"))
    val named = (fileLicences.map(_._2) ++ documents.flatMap(_.packages.map(_.licence)) ++
      Seq("LGPL-3.0-only", "GPL-3.0-only", "GPL-2.0-only", "LGPL-2.1-or-later", "Unicode-DFS-2016"))
      .flatMap(QtSbom.identifiers).distinct.filterNot(_ == "LicenseRef-Qt-Commercial").sorted
    val texts = sboms.flatMap(_.texts).toMap
    val missing = named.flatMap { id =>
      val text = if (id.startsWith("LicenseRef-")) texts.get(id).map { case (name, t) => name + "\n\n" + t }
        else spdxText(cache, id)
      text match {
        case Some(t) =>
          Files.write(new File(dir, id + ".txt").toPath, t.getBytes("UTF-8"))
          None
        case None => Some(id)
      }
    }
    if (missing.nonEmpty) log("QtLicences: no text found for " + missing.mkString(", "))
    // fcitx5-qt's, and ICU's own
    if (fcitx5) QtFiles.copy(Fcitx5Qt.licences(cache, version), new File(dir, "fcitx5-qt"))
    val icu = icuVersion(prefix, taken)
    icu.foreach { v =>
      val f = new File(new File(new File(cache, "icu"), v), "LICENSE")
      if (!f.isFile) QtSdk.download("https://raw.githubusercontent.com/unicode-org/icu/release-" + v.replace('.', '-') +
        "/icu4c/LICENSE", f)
      Files.copy(f.toPath, new File(dir, "ICU-" + v + ".txt").toPath)
    }
    val index = new StringBuilder
    index.append("What this bundle carries of Qt ").append(version).append(" and what it is licensed under, as Qt's SPDX\n")
      .append("documents (sbom/) say. Qt's own modules are used under the GNU LGPL v3 (LGPL-3.0-only.txt, which adds to\n")
      .append("GPL-3.0-only.txt); LicenseRef-Qt-Commercial is an alternative not taken. A licence's text is <identifier>.txt;\n")
      .append("the third parties within each module are in its document, their texts here too.\n\n")
    fileLicences.sortBy(_._1).foreach { case (p, l) => index.append(p).append("\n    ").append(l).append('\n') }
    if (fcitx5) index.append(Fcitx5Qt.plugin).append(" (plugins/platforminputcontexts, fcitx5-qt ").append(Fcitx5Qt.version)
      .append(", built against this Qt)\n    BSD-3-Clause (fcitx5-qt/)\n")
    if (missing.nonEmpty) index.append("\nNo text found for: ").append(missing.mkString(", ")).append('\n')
    Files.write(new File(dir, "INDEX.txt").toPath, index.toString.getBytes("UTF-8"))
    Files.write(new File(bundle, "SOURCE.md").toPath,
      source(cache, prefix, version, taken, documents, fcitx5, icu, app, contact).getBytes("UTF-8"))
  }

  /** ICU's version, as the bundle's copy of it is named (libicuuc.so.73.2: 73.2). */
  def icuVersion(prefix: File, taken: Seq[String]): Option[String] =
    if (!taken.exists(_.startsWith("lib/libicu"))) None
    else Option(new File(prefix, "lib").listFiles()).toSeq.flatten.map(_.getName)
      .collectFirst { case n if n.matches("libicuuc\\.so\\.\\d+\\.\\d+") => n.stripPrefix("libicuuc.so.") }

  /** SOURCE.md. */
  def source(cache: File, prefix: File, version: String, taken: Seq[String], documents: Seq[QtSbom], fcitx5: Boolean,
             icu: Option[String], app: String, contact: String): String = {
    val minor = version.split('.').take(2).mkString(".")
    val sb = new StringBuilder
    sb.append("# The sources of the Qt in ").append(app).append("\n\n")
    sb.append(app).append(" runs on **Qt ").append(version).append("**, which it carries in `lib/`, `plugins/`, `libexec/`, ")
      .append("`resources/` and `translations/`: the Qt Project's official open-source binaries for Linux (x86-64), ")
      .append("unmodified, used under the GNU Lesser General Public License v3 (`LICENSES/LGPL-3.0-only.txt`). ")
      .append("Every file of Qt's in it and its licence is in `LICENSES/INDEX.txt`; Qt's own SPDX documents for those ")
      .append("modules, with every third party in them (Chromium's, in Qt WebEngine), are in `LICENSES/sbom/`.\n\n")
    sb.append("## Qt's modules\n\n| module | version | source | built from |\n|---|---|---|---|\n")
    documents.filterNot(_.name.contains("chromium")).sortBy(_.name).foreach { d =>
      val url = if (d.name == "qtwebengine") {
        val m = d.version.split('.').take(2).mkString(".")
        QtSdk.site + "/official_releases/qtwebengine/" + m + "/" + d.version + "/src/qtwebengine-everywhere-src-" +
          d.version + ".tar.xz"
      } else QtSdk.site + "/official_releases/qt/" + minor + "/" + version + "/submodules/" + d.name +
        "-everywhere-src-" + version + ".tar.xz"
      val commit = d.packages.map(_.download).find(l => l.startsWith("git://code.qt.io/qt/" + d.name + ".git@"))
        .getOrElse("")
      sb.append("| ").append(d.name).append(" | ").append(d.version).append(" | ").append(url).append(" | `")
        .append(commit).append("` |\n")
    }
    if (documents.exists(_.name.contains("chromium")))
      sb.append("\nQt WebEngine's archive holds the Chromium it is built from (its `src/3rdparty`), with the build's ")
        .append("options: proprietary codecs off, as `config_qtwebengine.summary` of Qt's binaries says.\n")
    if (icu.nonEmpty) sb.append("\nICU ").append(icu.get).append(" (`lib/libicu*`, Qt's build of it, which Qt's Core ")
      .append("links): https://github.com/unicode-org/icu/releases/tag/release-").append(icu.get.replace('.', '-'))
      .append(" (`LICENSES/ICU-").append(icu.get).append(".txt`).\n")
    if (taken.exists(_.startsWith("lib/libavcodec"))) {
      val configuration = QtLicenceGate.strings(new File(prefix, taken.find(_.startsWith("lib/libavcodec")).get))
        .find(_.contains("--prefix=")).getOrElse("")
      val ffmpeg = "FFmpeg-n([0-9.]+)".r.findFirstMatchIn(configuration).map(_.group(1)).getOrElse("")
      val url = documents.flatMap(_.packages).find(_.name == "FFmpeg").map(_.download)
        .getOrElse("https://ffmpeg.org/releases/ffmpeg-" + ffmpeg + ".tar.gz")
      sb.append("\nFFmpeg ").append(ffmpeg).append(" (`lib/libav*`, `lib/libsw*`, Qt Multimedia's build of it, under the ")
        .append("LGPL v2.1 or later, as it says of itself): ").append(url).append(", configured as\n\n")
        .append("    ").append(configuration).append("\n")
    }
    if (fcitx5) sb.append("\nfcitx5-qt ").append(Fcitx5Qt.version).append("'s Qt 6 input context (`plugins/platforminputcontexts/")
      .append(Fcitx5Qt.plugin).append("`), built from ").append(Fcitx5Qt.url).append(" (SHA-256 `").append(Fcitx5Qt.sha256)
      .append("`) against this Qt, BSD-3-Clause (`LICENSES/fcitx5-qt/`).\n")
    sb.append("\n## The binaries\n\nFetched from the Qt Project's repository for its online installer, each checked ")
      .append("against the SHA-1 Qt publishes beside it:\n\n| archive | SHA-256 | SHA-1 | from |\n|---|---|---|---|\n")
    QtSdk.checksums(cache, version).foreach { line =>
      line.split("  ").toSeq match {
        case Seq(sha256, sha1, _, file, url) => sb.append("| ").append(file).append(" | `").append(sha256)
          .append("` | `").append(sha1).append("` | ").append(url).append(" |\n")
        case _ =>
      }
    }
    sb.append("\n## Using another Qt\n\nQt is linked dynamically and carried as Qt ships it. Each library in `lib/` ")
      .append("may be replaced by another build of it (Qt ").append(minor).append(" or later in the 6 series, from the ")
      .append("sources above, changed or not): the program finds its libraries in `lib/` (its run path is ")
      .append("`$ORIGIN/../lib`, and each of Qt's libraries finds the rest beside it, `$ORIGIN`), and Qt finds its ")
      .append("plugins and Qt WebEngine's process and data beside `lib/` (Qt's prefix is the directory over `lib/`; ")
      .append("`bin/qt.conf` says so for the program).\n")
    sb.append("\n## Written offer\n\nFor at least three years from the day you received this copy of ").append(app)
      .append(", and for as long as its publisher offers spare parts or support for it, its publisher will give anyone ")
      .append("who asks the complete corresponding source code of every part of it licensed under the GNU LGPL or GPL ")
      .append("(Qt, Qt WebEngine with the Chromium in it, FFmpeg where it is carried, and fcitx5-qt's plugin), as ")
      .append("named above, on a medium customarily used for software interchange, for no more than the cost of ")
      .append("making that copy. Ask: ").append(contact).append(". The same sources are also at the addresses above, ")
      .append("which the Qt Project keeps.\n")
    sb.toString
  }
}
