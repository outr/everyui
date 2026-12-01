package everyui.sbt

import java.io.File
import java.nio.file.{Files, LinkOption, Path, StandardCopyOption}
import scala.jdk.CollectionConverters.*

/** The Qt bundle's file work, on the JDK alone (these helpers compile without sbt): a tree deleted, copied, and its size,
  * links kept as links and never followed. */
object QtFiles {
  /** `f` and everything under it gone, a link itself and not what it names. */
  def delete(f: File): Unit = {
    val p = f.toPath
    if (Files.isDirectory(p, LinkOption.NOFOLLOW_LINKS)) {
      val s = Files.list(p)
      try s.iterator().asScala.toList.foreach(c => delete(c.toFile))
      finally s.close()
    }
    Files.deleteIfExists(p)
  }

  /** The tree at `from` copied to `to`. */
  def copy(from: File, to: File): Unit = {
    val root = from.toPath
    val s = Files.walk(root)
    try s.iterator().asScala.toList.foreach { p =>
      val target = to.toPath.resolve(root.relativize(p).toString)
      if (Files.isDirectory(p, LinkOption.NOFOLLOW_LINKS)) Files.createDirectories(target)
      else {
        Files.createDirectories(target.getParent)
        Files.copy(p, target, StandardCopyOption.REPLACE_EXISTING, LinkOption.NOFOLLOW_LINKS)
      }
    } finally s.close()
  }

  /** The bytes of every file under `f`. */
  def size(f: File): Long = {
    val s = Files.walk(f.toPath)
    try s.iterator().asScala.filter(p => Files.isRegularFile(p, LinkOption.NOFOLLOW_LINKS)).map(p => Files.size(p)).sum
    finally s.close()
  }
}
