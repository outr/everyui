package everyui.sbt

import java.io.File
import java.nio.charset.StandardCharsets.UTF_8
import java.nio.file.{Files, StandardCopyOption}
import java.util.regex.Matcher

/** The web app's workers (`everyuiWebWorkers`) with each one's linked Scala.js (`linked`, by name: what
  * `everyuiWebWorkerLinkJS` links from its `entry`), as `everyuiWebWorkerFiles` gives them. From the bundle task, once
  * the scripts have written the page:
  *
  * {{{
  *   everyuiWebScripts.value.writeTo(out, baseDirectory.value / "index.html")
  *   everyuiWebWorkerFiles.value.writeTo(out)
  * }}}
  */
case class WebWorkerFiles(workers: Seq[WebWorker], linked: Map[String, File]) {
  /** Writes each worker's files into `out/everyui-workers/<name>/` (its scripts and .wasm at their paths, its Scala.js
    * as main.js, and the script that loads them as worker.js: `WebWorker.bootstrap`), and names each worker in
    * `out/index.html`, ahead of its `</head>`:
    *
    * {{{
    *   <meta name="everyui-worker" data-name="crypto" content="everyui-workers/crypto/worker.js?v=1a2b3c4d5e6f">
    * }}}
    *
    * which `Worker("crypto")` reads, and `WebBundle.seal` moves under its base with the rest. Answers the files
    * written. */
  def writeTo(out: File): Seq[File] = if (workers.isEmpty) Nil else {
    val names = workers.map(_.name)
    if (names.distinct.size != names.size) sys.error("two web workers of the same name: " + names.diff(names.distinct).mkString(", "))
    val page = new File(out, "index.html")
    if (!page.isFile) sys.error(s"$out has no index.html to name its workers in: write the scripts first")
    val written = workers.map { w =>
      val dir = new File(out, WebWorker.directory + "/" + w.name)
      dir.mkdirs()
      // a file copied to its path in the worker's directory, named as the worker's script names it
      def put(from: File, path: String): (File, String) = {
        if (!from.isFile) sys.error(s"the web worker ${w.name}'s $path (from $from) is not there")
        val target = new File(dir, path)
        target.getParentFile.mkdirs()
        Files.copy(from.toPath, target.toPath, StandardCopyOption.REPLACE_EXISTING)
        target -> (path + "?v=" + WebScripts.hash(Files.readAllBytes(target.toPath)))
      }
      val scripts = w.scripts.map(a => put(a.file, a.path))
      val wasm = w.wasm.map(a => put(a.file, a.path))
      val main = w.entry.map { entry =>
        val js = linked.getOrElse(w.name, sys.error(s"the web worker ${w.name}'s entry $entry was not linked"))
        put(js, WebWorker.main)
      }
      val script = WebWorker.bootstrap(w.name, scripts.map(_._2), wasm.map(_._2), w.init, main.map(_._2))
      val bootstrap = new File(dir, WebWorker.script)
      Files.write(bootstrap.toPath, script.getBytes(UTF_8))
      val meta = s"""  <meta name="everyui-worker" data-name="${w.name}" content="${WebWorker.directory}/${w.name}/""" +
        s"""${WebWorker.script}?v=${WebScripts.hash(script.getBytes(UTF_8))}">\n"""
      (scripts.map(_._1) ++ wasm.map(_._1) ++ main.map(_._1) :+ bootstrap, meta)
    }
    val html = new String(Files.readAllBytes(page.toPath), UTF_8)
    if (!html.toLowerCase.contains("</head>")) sys.error(s"$page has no </head> to name its workers before")
    Files.write(page.toPath, html.replaceFirst("(?i)</head>", Matcher.quoteReplacement(written.map(_._2).mkString + "</head>"))
      .getBytes(UTF_8))
    written.flatMap(_._1)
  }
}
