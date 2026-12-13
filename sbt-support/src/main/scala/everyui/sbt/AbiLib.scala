package everyui.sbt

import java.io.File

/** An app's own native library on Android for one ABI (`everyuiAndroidJniLibs`): arm64-v8a, x86_64, armeabi-v7a or
  * x86, and the built file, named as System.loadLibrary finds it (lib<name>.so for loadLibrary("<name>")). The APK and
  * the app bundle carry it at lib/<abi>/<its name>, stored, not compressed, and page-aligned to 16 KB (NativeLibs). */
final case class AbiLib(abi: String, file: File) {
  /** Its place in an APK or a bundle's module. */
  def entry: String = "lib/" + abi + "/" + file.getName
}

object AbiLib {
  /** The ABIs Android has, each with the ELF class (1 for 32-bit, 2 for 64-bit) and machine its libraries are built
    * for. */
  val abis: Map[String, (Int, Int)] = Map(
    "arm64-v8a" -> (2, 183),
    "x86_64" -> (2, 62),
    "armeabi-v7a" -> (1, 40),
    "x86" -> (1, 3))
}
