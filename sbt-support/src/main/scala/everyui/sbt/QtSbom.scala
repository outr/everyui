package everyui.sbt

import java.io.File
import java.nio.file.Files

/** The SPDX documents Qt's binaries carry (sbom/, one a module, in SPDX's tag-value form): what each installed file is
  * licensed under (FileName, LicenseConcluded), the modules' packages, where their sources are (the git commit each was
  * built from), and the texts of the licences SPDX has no identifier for (LicenseRef-..., Chromium's third parties
  * among them). The Qt bundle's licence gate (QtLicenceGate) and its LICENSES/ and SOURCE.md (QtLicences) read them. */
final case class QtSbom(document: File, files: Map[String, String], packages: Seq[QtSbom.Package],
                        texts: Map[String, (String, String)]) {
  /** The module the document is of (qtbase, qtwebengine-chromium-webengine), and its version. */
  def name: String = document.getName.stripSuffix(".spdx").replaceAll("-\\d+(\\.\\d+)*$", "")
  def version: String = "-(\\d+(\\.\\d+)*)$".r.findFirstMatchIn(document.getName.stripSuffix(".spdx")).map(_.group(1)).getOrElse("")
}

object QtSbom {
  /** A package of a document: its name, licence (as SPDX writes it) and where its source is. */
  final case class Package(name: String, licence: String, download: String)

  /** Every binary document in `prefix`/sbom (the module's, not its sources' *.source.spdx). */
  def all(prefix: File): Seq[QtSbom] =
    Option(new File(prefix, "sbom").listFiles()).toSeq.flatten
      .filter(f => f.getName.endsWith(".spdx") && !f.getName.endsWith(".source.spdx")).sortBy(_.getName).map(read)

  /** One document. */
  def read(file: File): QtSbom = {
    val lines = Files.readAllLines(file.toPath).toArray.map(_.toString).toVector
    val files = Map.newBuilder[String, String]
    val packages = Vector.newBuilder[Package]
    val texts = Map.newBuilder[String, (String, String)]
    var i = 0
    // a value, which <text>...</text> may carry over several lines
    def value(at: Int): (String, Int) = {
      val first = lines(at).substring(lines(at).indexOf(':') + 1).trim
      if (!first.startsWith("<text>")) (first, at + 1)
      else {
        val sb = new StringBuilder(first.stripPrefix("<text>"))
        var j = at
        while (!sb.toString.endsWith("</text>") && j + 1 < lines.length) {
          j += 1
          sb.append('\n').append(lines(j))
        }
        (sb.toString.stripSuffix("</text>"), j + 1)
      }
    }
    var fileName: Option[String] = None
    var pkg: Option[String] = None
    var pkgLicence = ""
    var pkgDownload = ""
    var licenceId: Option[String] = None
    var licenceText = ""
    var licenceName = ""
    def endPackage(): Unit = pkg.foreach { n =>
      packages += Package(n, pkgLicence, pkgDownload)
      pkg = None
      pkgLicence = ""
      pkgDownload = ""
    }
    def endLicence(): Unit = licenceId.foreach { id =>
      texts += id -> (licenceName, licenceText)
      licenceId = None
      licenceText = ""
      licenceName = ""
    }
    while (i < lines.length) {
      val line = lines(i)
      val key = if (line.contains(':')) line.substring(0, line.indexOf(':')) else ""
      val (v, next) = if (key.nonEmpty) value(i) else ("", i + 1)
      key match {
        case "FileName" => endPackage(); endLicence(); fileName = Some(v.stripPrefix("./"))
        case "LicenseConcluded" => fileName.foreach(f => files += f -> v); fileName = None
        case "PackageName" => endPackage(); endLicence(); fileName = None; pkg = Some(v)
        case "PackageLicenseConcluded" => pkgLicence = v
        case "PackageDownloadLocation" => pkgDownload = v
        case "LicenseID" => endPackage(); endLicence(); fileName = None; licenceId = Some(v)
        case "ExtractedText" => licenceText = v
        case "LicenseName" => licenceName = v
        case _ =>
      }
      i = next
    }
    endPackage()
    endLicence()
    QtSbom(file, files.result(), packages.result(), texts.result())
  }

  /** The SPDX licence identifiers an expression names ("A OR (B AND C WITH D)": A, B, C and the exception D). */
  def identifiers(expression: String): Seq[String] =
    expression.split("[\\s()]+").toSeq.filter(_.nonEmpty).filterNot(Set("OR", "AND", "WITH")).filterNot(_ == "NOASSERTION")
}
