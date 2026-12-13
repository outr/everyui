package everyui.nativelib

import java.nio.file.{Path, Paths}
import java.util.concurrent.ConcurrentHashMap

/** An app's own native library on Android: the one the APK carries for the device's ABI at lib/<abi>/ (sbt-everyui's
  * `everyuiAndroidJniLibs`), loaded by System.loadLibrary, which ties it to the app's class loader so the app's
  * classes find their native methods in it (JNI's Java_<class>_<method>; R8 keeps those names, and `everyuiAndroidKeep`
  * any class the library calls back into by name).
  *
  * Its file is where the class loader finds it: with android:extractNativeLibs="false", as sbt-everyui writes the
  * manifest, a place inside the installed APK (.../base.apk!/lib/arm64-v8a/libvoidcraft_mls.so) that the system maps
  * the library from as it is, so it is no file of its own on the device; where the installer copied the libraries
  * out, under applicationInfo.nativeLibraryDir. Either says why where it cannot, and neither throws. */
object NativeLibrary {
  // the files as strings: java.nio.file is Android 8's, and this class loads on Android 6 too
  private val loaded = new ConcurrentHashMap[String, String]()

  /** Where the library `name` is, as the app's class loader finds it, or why it is not there. */
  def place(name: String): Either[String, String] = {
    val found = getClass.getClassLoader match {
      case l: dalvik.system.BaseDexClassLoader => Option(l.findLibrary(name))
      case _ => None
    }
    found.orElse(directory.map(d => new java.io.File(d, System.mapLibraryName(name))).filter(_.isFile).map(_.getPath)) match {
      case Some(p) => Right(p)
      case None => Left(s"the APK has no ${System.mapLibraryName(name)} for this device's ABIs " +
        s"(${android.os.Build.SUPPORTED_ABIS.mkString(", ")}): everyuiAndroidJniLibs names one for each ABI it runs on")
    }
  }

  /** The library `name` loaded, and where it is; once, a second call answering the first's place. */
  def loadPlace(name: String): Either[String, String] = Option(loaded.get(name)) match {
    case Some(p) => Right(p)
    case None => place(name) match {
      case Left(why) => Left(why)
      case Right(p) =>
        try {
          System.loadLibrary(name)
          loaded.put(name, p)
          Right(p)
        } catch {
          case e: UnsatisfiedLinkError => Left(s"$p did not load: ${e.getMessage}")
          case e: SecurityException => Left(s"$p may not be loaded here: ${e.getMessage}")
        }
    }
  }

  /** The library `name` loaded, and where it is as a path (as on the desktop's JVM): Android 8 or later, the first
    * with java.nio.file; on an older Android loadPlace does the same with the place as a string. */
  def load(name: String): Either[String, Path] =
    if (android.os.Build.VERSION.SDK_INT >= 26) loadPlace(name) match {
      case Left(why) => Left(why)
      case Right(p) => Right(Paths.get(p))
    }
    else Left("NativeLibrary.load answers a java.nio.file.Path, which Android 8 (API 26) brings: below it use " +
      "NativeLibrary.loadPlace")

  /** The directory the installer copies the APK's libraries out to, where it does (extractNativeLibs not false). */
  private def directory: Option[String] =
    try {
      val context = everyui.render.Host.activity
      val c: android.content.Context = if (context != null) context else everyui.activity.ServiceRuntime.context
      Option(c.getApplicationInfo.nativeLibraryDir)
    } catch { case _: Throwable => None }
}
