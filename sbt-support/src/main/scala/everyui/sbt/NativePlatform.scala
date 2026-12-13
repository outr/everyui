package everyui.sbt

/** A desktop an app's own native library is built for (NativeLib): its operating system and processor, as a bundle
  * names them, and the file name the JVM gives a library there (System.mapLibraryName's: lib<name>.so on Linux,
  * lib<name>.dylib on macOS, <name>.dll on Windows), the name the bundle puts it under so NativeLibrary.load finds it.
  * Only Linux has a bundle today (the Qt backend's, QtBundle); the macOS and Windows entries are there so one build
  * names every desktop's file, and are not yet checked on a Mac or on Windows. */
enum NativePlatform(val os: String, val arch: String) {
  case LinuxX64 extends NativePlatform("linux", "x86_64")
  case LinuxArm64 extends NativePlatform("linux", "aarch64")
  case MacArm64 extends NativePlatform("macos", "aarch64")
  case MacX64 extends NativePlatform("macos", "x86_64")
  case WindowsX64 extends NativePlatform("windows", "x86_64")
  case WindowsArm64 extends NativePlatform("windows", "aarch64")

  /** The library `name` as a file on this platform. */
  def fileName(name: String): String = os match {
    case "linux" => "lib" + name + ".so"
    case "macos" => "lib" + name + ".dylib"
    case _ => name + ".dll"
  }

  /** As a Qt bundle's natives directory names it (QtNatives.platform): linux-x86_64. */
  def label: String = os + "-" + arch
}

object NativePlatform {
  /** The platform of the JVM's os.name and os.arch, where it is one of these. */
  def of(osName: String, osArch: String): Option[NativePlatform] = {
    val name = osName.toLowerCase
    val os = if (name.startsWith("linux")) "linux" else if (name.startsWith("mac") || name.contains("darwin")) "macos"
      else if (name.startsWith("windows")) "windows" else name
    val arch = osArch.toLowerCase match {
      case "amd64" | "x86_64" | "x64" => "x86_64"
      case "aarch64" | "arm64" => "aarch64"
      case other => other
    }
    values.find(p => p.os == os && p.arch == arch)
  }

  /** The machine the build runs on, where it is one of these. */
  def current: Option[NativePlatform] = of(sys.props.getOrElse("os.name", ""), sys.props.getOrElse("os.arch", ""))
}
