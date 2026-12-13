package everyui.sbt

import java.io.File

/** An app's own native library on the desktop (`everyuiNativeLibraries`): its name as the app loads it
  * (NativeLibrary.load("voidcraft_mls")), and its file for each desktop it is built for. A bundle carries the file for
  * the platform it is made on in its lib/, under the name the JVM gives the library there (NativePlatform.fileName),
  * and its launcher puts lib/ on java.library.path. */
final case class NativeLib(name: String, files: Map[NativePlatform, File]) {
  /** The file for `platform`, where the app gave one. */
  def file(platform: NativePlatform): Option[File] = files.get(platform)
}
