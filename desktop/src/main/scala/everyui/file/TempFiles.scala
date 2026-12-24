package everyui.file

import java.io.{File, IOException}
import java.nio.file.{Files as Nio, LinkOption, Path, Paths}
import java.nio.file.attribute.UserPrincipal

/** A desktop run's own files (`RunFiles`), in the temporary directory every program of the machine shares: a directory
  * only its user can read (as `createTempDirectory` makes one), deleted as the app exits, and told as this user's by its
  * owner. JavaFX's and Qt's. */
private[everyui] object TempFiles {
  /** Those of the process `pid`, `alive` saying whether a process is running. */
  def apply(pid: Long, alive: Long => Boolean, root: File = new File(System.getProperty("java.io.tmpdir"))): RunFiles = {
    // a file made here is this user's: what the others' owners are held against, asked only where something is left
    lazy val user: Option[UserPrincipal] = try {
      val probe = Nio.createTempFile(root.toPath, "everyui-", ".tmp")
      try owner(probe) finally Nio.delete(probe)
    } catch { case _: IOException => None }
    new RunFiles(root, pid.toString + (if (namespace.isEmpty) "" else "." + namespace), name => {
      val dir = Nio.createTempDirectory(root.toPath, name).toFile
      dir.deleteOnExit()
      dir
    }, run => going(run, alive), f => !Nio.isSymbolicLink(f.toPath) && user.nonEmpty && owner(f.toPath) == user)
  }

  // whether `run` may still be going: a process running, or one numbered where this one cannot see it
  private def going(run: String, alive: Long => Boolean): Boolean = {
    val (pid, numbered) = run.span(_ != '.')
    (numbered.nonEmpty && numbered.drop(1) != namespace) || pid.toLongOption.forall(alive)
  }

  /** Where Linux numbers this process (its pid namespace): a container sharing the temporary directory numbers its own,
    * so a number says nothing across the two. "" elsewhere. */
  private[file] lazy val namespace: String =
    try Nio.readSymbolicLink(Paths.get("/proc/self/ns/pid")).toString.filter(c => c >= '0' && c <= '9')
    catch { case _: Exception => "" }

  private def owner(path: Path): Option[UserPrincipal] =
    try Some(Nio.getOwner(path, LinkOption.NOFOLLOW_LINKS))
    catch { case _: IOException | _: UnsupportedOperationException => None }
}
