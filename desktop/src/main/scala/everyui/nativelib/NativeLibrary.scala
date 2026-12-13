package everyui.nativelib

import java.io.File
import java.lang.foreign.{Arena, SymbolLookup}
import java.nio.file.{Files, Path, Paths}
import java.util.concurrent.ConcurrentHashMap

/** An app's own native library on the desktop's JVM (the JavaFX backend and the Qt backend on the JVM): found by its
  * name where a bundle puts it (sbt-everyui's `everyuiNativeLibraries`: the bundle's lib/, which its launcher puts on
  * java.library.path, as `run` puts its own copy), as the JVM names it there (System.mapLibraryName: libvoidcraft_mls.so
  * on Linux, libvoidcraft_mls.dylib on macOS, voidcraft_mls.dll on Windows).
  *
  * `load` is for a library of JNI functions: System.load ties it to this class's loader, the class path's, so the
  * app's classes beside EveryUI's find their native methods in it. `lookup` is for one called through FFM, Java 22's
  * foreign functions (the Qt backend's own way to its layer): its symbols for Linker.downcallHandle, the JVM run with
  * --enable-native-access=ALL-UNNAMED (a bundle's launcher and the plugin's `run` are). Either says why where it
  * cannot, and neither throws.
  *
  * Linux is checked; macOS and Windows find the file by the same rule and are not yet checked there. */
object NativeLibrary {
  private val loaded = new ConcurrentHashMap[String, Path]()
  private val lookups = new ConcurrentHashMap[String, SymbolLookup]()

  /** Where libraries are looked for: java.library.path's directories, then the Qt layer's (-Deveryui.qt.lib, a Qt
    * bundle's lib/ too). */
  def directories: Seq[Path] =
    (Option(System.getProperty("java.library.path")).toSeq.flatMap(_.split(File.pathSeparator)) ++
      Option(System.getProperty("everyui.qt.lib")).toSeq).map(_.trim).filter(_.nonEmpty).distinct.map(Paths.get(_))

  /** The file of the library `name` in the first of `in` that has it, or which were looked in. */
  def find(name: String, in: Seq[Path]): Either[String, Path] = {
    val file = System.mapLibraryName(name)
    in.map(_.resolve(file)).find(p => Files.isRegularFile(p)) match {
      case Some(p) => Right(p.toAbsolutePath)
      case None => Left(s"no $file in " + (if (in.isEmpty) "java.library.path (it is empty)" else in.mkString(", ")))
    }
  }

  /** The library `name` loaded (System.load) from where it is found (`directories`): its file, or why not. Loaded once;
    * a second call answers the first's file. */
  def load(name: String): Either[String, Path] = load(name, directories)

  /** The library `name` loaded from the first of `in` that has it. */
  def load(name: String, in: Seq[Path]): Either[String, Path] = Option(loaded.get(name)) match {
    case Some(p) => Right(p)
    case None => find(name, in) match {
      case Left(why) => Left(why)
      case Right(p) =>
        try {
          System.load(p.toString)
          loaded.put(name, p)
          Right(p)
        } catch {
          case e: UnsatisfiedLinkError => Left(s"$p did not load: ${e.getMessage}")
          case e: SecurityException => Left(s"$p may not be loaded here: ${e.getMessage}")
        }
    }
  }

  /** The symbols of the library `name`, from where it is found (`directories`), for FFM's downcall handles; the
    * library opened once, for as long as the program runs (the global arena). */
  def lookup(name: String): Either[String, SymbolLookup] = lookup(name, directories)

  /** The symbols of the library `name`, from the first of `in` that has it. */
  def lookup(name: String, in: Seq[Path]): Either[String, SymbolLookup] = Option(lookups.get(name)) match {
    case Some(l) => Right(l)
    case None => find(name, in) match {
      case Left(why) => Left(why)
      case Right(p) =>
        try {
          val l = SymbolLookup.libraryLookup(p, Arena.global())
          lookups.put(name, l)
          Right(l)
        } catch {
          case e: IllegalArgumentException => Left(s"$p did not open: ${e.getMessage}")
          case e: IllegalCallerException => Left(s"$p may not be opened without native access: run the JVM with " +
            s"--enable-native-access=ALL-UNNAMED (${e.getMessage})")
        }
    }
  }
}
