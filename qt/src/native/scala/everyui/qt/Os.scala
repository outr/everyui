package everyui.qt

import scala.scalanative.reflect.Reflect
import scala.scalanative.unsafe.*

/** What the Qt backend asks of the system beside the Qt layer, on Scala Native: the process's number, a file locked
  * while `f` runs (another window waits for it), the command that starts this program again, and a class of an
  * optional module made by its name (the web guests, the players). The JVM's edition (qt/src/jvm) has the same over the
  * JDK. */
object Os {
  def pid(): Long = scala.scalanative.posix.unistd.getpid().toLong

  /** `f` with the lock on the file at `path` held. */
  def exclusive(path: String)(f: => Unit): Unit = {
    val fd = Zone.acquire { implicit z => Posix.open(toCString(path), 64 | 2 | 524288, 384) }   // O_CREAT | O_RDWR | O_CLOEXEC, 0600
    try {
      if (fd >= 0) Posix.flock(fd, 2)   // LOCK_EX
      f
    }
    finally if (fd >= 0) Posix.close(fd)
  }

  /** This binary, to start another window with. */
  def self(): List[String] = List(
    try java.nio.file.Files.readSymbolicLink(java.nio.file.Paths.get("/proc/self/exe")).toString
    catch { case _: Exception => "/proc/self/exe" })

  /** The class `name` made, where the build has it: an `Instantiable` of an optional module's. */
  def made[T](name: String): Option[T] =
    Reflect.lookupInstantiatableClass(name).map(_.newInstance().asInstanceOf[T])

  @extern private object Posix {
    def open(path: CString, flags: CInt, mode: CInt): CInt = extern
    @blocking def flock(fd: CInt, operation: CInt): CInt = extern
    def close(fd: CInt): CInt = extern
  }
}
