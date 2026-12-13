package everyui.secure

import java.io.{File, FileOutputStream, IOException}
import java.nio.file.Files

/** Key files in a directory of the app's own, readable and writable by the person's account alone: a name's file is
  * `<name><suffix>` (names are letters, digits, '.', '-' and '_', so a name is a file's name as it is). A file is
  * written whole beside its place, its permissions set before a byte goes in, and renamed into it, so a write cut short
  * leaves no half a key. The JVM's and Scala Native's (Qt) desktops both. */
final class KeyFiles(val directory: File, suffix: String) {
  private def file(name: String): File = new File(directory, name + suffix)

  /** The bytes kept under `name`; None where there is no file. */
  def read(name: String): Option[Array[Byte]] = {
    val f = file(name)
    if (f.isFile) Some(Files.readAllBytes(f.toPath)) else None
  }

  /** `bytes` kept under `name`, in place of any kept there before. */
  def write(name: String, bytes: Array[Byte]): Unit = {
    if (!directory.isDirectory && !directory.mkdirs() && !directory.isDirectory)
      throw new IOException("Cannot make the key directory " + directory)
    KeyFiles.ownOnly(directory, dir = true)
    val target = file(name)
    val temp = new File(directory, "." + name + "." + java.lang.Long.toHexString(System.nanoTime()) + ".tmp")
    try {
      if (!temp.createNewFile()) throw new IOException("Cannot make " + temp)
      KeyFiles.ownOnly(temp, dir = false)
      val out = new FileOutputStream(temp)
      try {
        out.write(bytes)
        out.getFD.sync()
      } finally out.close()
      if (!temp.renameTo(target)) {
        // (Windows renames over no file that is there)
        target.delete()
        if (!temp.renameTo(target)) throw new IOException("Cannot keep " + target)
      }
    } finally temp.delete()
  }

  /** The file under `name` deleted, where there is one. */
  def delete(name: String): Unit = {
    val f = file(name)
    if (f.exists && !f.delete() && f.exists) throw new IOException("Cannot delete " + f)
  }
}

object KeyFiles {
  /** The directory a desktop keeps key files in: `SecureKeys.directory`, or the app's own data directory for its
    * system (`$XDG_DATA_HOME/<app>/secure-keys`, `~/Library/Application Support/<app>/secure-keys`,
    * `%LOCALAPPDATA%\<app>\secure-keys`). */
  def place(): File =
    if (SecureKeys.directory.nonEmpty) new File(SecureKeys.directory)
    else {
      val os = System.getProperty("os.name", "").toLowerCase
      val home = System.getProperty("user.home", ".")
      val app = SecureKeys.appName.map(c => if (c.isLetterOrDigit || c == '.' || c == '-' || c == '_' || c == ' ') c else '_')
      val data =
        if (os.startsWith("mac") || os.contains("darwin")) new File(home, "Library/Application Support")
        else if (os.startsWith("windows")) Option(System.getenv("LOCALAPPDATA")).map(new File(_)).getOrElse(new File(home, "AppData/Local"))
        else Option(System.getenv("XDG_DATA_HOME")).filter(_.nonEmpty).map(new File(_)).getOrElse(new File(home, ".local/share"))
      new File(new File(data, app), "secure-keys")
    }

  // readable, writable (and, for a directory, enterable) by the owner alone; on Windows the profile's own ACLs are
  // what keep another account out
  private def ownOnly(f: File, dir: Boolean): Unit = {
    f.setReadable(false, false)
    f.setWritable(false, false)
    f.setExecutable(false, false)
    f.setReadable(true, true)
    f.setWritable(true, true)
    if (dir) f.setExecutable(true, true)
  }
}
