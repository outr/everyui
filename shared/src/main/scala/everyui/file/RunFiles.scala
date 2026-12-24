package everyui.file

import java.io.File

/** The files this run of the app writes for itself in `root` (the temporary directory, an Android app's cache): in a
  * directory named for the run, `everyui-sources-<run>-<n>`, which `make` makes given its name up to the number; and
  * what runs that were killed left in `root`, let go as the app starts (`clear`).
  *
  * Another app of EveryUI's, or another process of this one, may be running: only what is named exactly as EveryUI
  * names it, is `ours` (this user's own, and no symbolic link) and is of a run no longer `going` is deleted. A `run` is
  * its process's number, with whatever else tells it apart. `old` says which names of versions before are nobody's now;
  * a directory of theirs with no process in its name (`everyui-sources<n>`) is otherwise left, as it may be in use. */
private[everyui] class RunFiles(root: File, run: String, make: String => File, going: String => Boolean,
                                ours: File => Boolean, old: String => Boolean = _ => false) {
  private var made: File = null

  /** This run's directory, made the first time it is wanted, and again where the system has cleared it away. */
  def directory(): File = synchronized {
    if (made == null || !made.isDirectory) made = make(RunFiles.prefix + run + "-")
    made
  }

  /** What earlier runs left in `in` deleted. On any thread, whenever: this run's own directory is never taken. */
  def clear(in: File = root): Unit = {
    // (listed while no directory of this run's can be being made: one with this run's name that is not `made` is of an
    // earlier process that had the same number)
    val left = synchronized {
      Option(in.listFiles()).toList.flatten.filter(f => leftover(f.getName) && (made == null || f.getName != made.getName))
    }
    left.filter(ours).foreach(remove)
  }

  private def leftover(name: String): Boolean = name match {
    case RunFiles.Directory(of) => of == run || !going(of)
    case RunFiles.Paste(of) => !going(of)
    case _ => old(name)
  }

  // a file, or a directory with EveryUI's files in it: one holding anything else stays, with that
  private def remove(f: File): Unit = {
    if (f.isDirectory) Option(f.listFiles()).toList.flatten
      .filter(k => k.getName.startsWith("everyui-") && ours(k) && !k.isDirectory).foreach(k => k.delete())
    f.delete()
    ()
  }
}

private[everyui] object RunFiles {
  /** The start of a run's directory's name. */
  val prefix: String = "everyui-sources-"

  // a run's directory, and a picture Qt kept of a paste before 0.1.109, each with the run in its name
  private val Directory = "everyui-sources-([0-9]+(?:\\.[0-9]+)?)-[0-9]+".r
  private val Paste = "everyui-paste-([0-9]+)-[0-9]+\\.png".r

  /** Whether `f` is itself what its path names, and no symbolic link. */
  def plain(f: File): Boolean =
    try new File(f.getAbsoluteFile.getParentFile.getCanonicalFile, f.getName) == f.getCanonicalFile
    catch { case _: java.io.IOException => false }
}
