package everyui.qt;

import java.io.IOException;
import java.io.InputStream;
import java.lang.foreign.Arena;
import java.lang.foreign.MemorySegment;
import java.lang.foreign.SymbolLookup;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.Map;

/**
 * The Qt layer's shared libraries on the JVM, found and loaded as the bindings (Lib, MediaLib, WebLib) are first used:
 * libeveryui_qt.so, and beside it libeveryui_qt_media.so and libeveryui_qt_web.so, which need it (their DT_NEEDED,
 * found through their $ORIGIN), each loaded only when its module is used, so a tray app never loads Qt Multimedia.
 *
 * Where they are: the directory -Deveryui.qt.lib names (or the directory of the file it names), else the class path's
 * /native/&lt;os&gt;-&lt;arch&gt;/ (everyui-qt-jvm-natives-linux-x86_64's prebuilt ones, or an app's own that sbt-everyui
 * built against the machine's Qt), copied out once into $XDG_CACHE_HOME/everyui-qt/&lt;hash&gt;/ (~/.cache by default),
 * a directory for each build of the core library.
 */
public final class QtLibrary {
  private QtLibrary() {}

  private static final Map<String, SymbolLookup> loaded = new HashMap<>();
  private static Path directory;
  // whether the libraries are copied out of the class path, rather than where -Deveryui.qt.lib says
  private static boolean copied;

  /** The platform's directory under /native/: linux-x86_64, linux-aarch64. */
  public static String platform() {
    String os = System.getProperty("os.name", "").toLowerCase().startsWith("linux") ? "linux"
      : System.getProperty("os.name", "").toLowerCase().replace(' ', '-');
    String arch = switch (System.getProperty("os.arch", "")) {
      case "amd64", "x86_64" -> "x86_64";
      case "aarch64", "arm64" -> "aarch64";
      default -> System.getProperty("os.arch", "");
    };
    return os + "-" + arch;
  }

  /** The library lib`name`.so, loaded for good once. */
  public static synchronized SymbolLookup lookup(String name) {
    SymbolLookup had = loaded.get(name);
    if (had != null) return had;
    Path file = directory().resolve("lib" + name + ".so");
    if (copied) extract(name, directory());
    if (!Files.isRegularFile(file)) {
      throw new IllegalStateException("EveryUI's Qt layer: no " + file.getFileName() + " in " + directory() +
        " (add everyui-qt-jvm-natives-" + platform() + ", or build it with sbt-everyui's EveryUIQtJvmPlugin, " +
        "or name its directory with -Deveryui.qt.lib)");
    }
    SymbolLookup lookup;
    try {
      lookup = SymbolLookup.libraryLookup(file, Arena.global());
    } catch (IllegalArgumentException e) {
      throw new IllegalStateException("EveryUI's Qt layer: " + file + " did not load, most likely for want of Qt 6.4 or " +
        "later's own libraries (Widgets and Svg" + (name.endsWith("media") ? ", Multimedia" : "") +
        (name.endsWith("web") ? ", WebEngine" : "") + "): install them (Debian and Ubuntu: libqt6widgets6, libqt6svg6" +
        (name.endsWith("media") ? ", libqt6multimedia6" : "") + (name.endsWith("web") ? ", libqt6webenginewidgets6" : "") +
        "; `ldd " + file + "` names what is missing)", e);
    }
    loaded.put(name, lookup);
    return lookup;
  }

  /** `symbol` in `library`, failing where it is not there: the library was built from another everyui.h. */
  public static MemorySegment find(SymbolLookup library, String symbol) {
    return library.find(symbol).orElseThrow(() ->
      new IllegalStateException("EveryUI's Qt layer has no " + symbol + ": a library of another EveryUI's"));
  }

  /** What a downcall threw, as the caller's to throw. */
  public static RuntimeException failed(Throwable t) {
    if (t instanceof RuntimeException r) return r;
    if (t instanceof Error e) throw e;
    return new IllegalStateException(t);
  }

  /** What a callback threw, said where it cannot go further: an exception may not cross back into C. */
  public static void uncaught(Throwable t) {
    System.err.println("[everyui] an event failed: " + t);
    t.printStackTrace();
  }

  private static synchronized Path directory() {
    if (directory != null) return directory;
    String given = System.getProperty("everyui.qt.lib", "");
    if (!given.isEmpty()) {
      Path p = Paths.get(given).toAbsolutePath();
      directory = Files.isDirectory(p) ? p : p.getParent();
      return directory;
    }
    byte[] core = resource("everyui_qt");
    if (core == null) {
      throw new IllegalStateException("EveryUI's Qt layer: no /native/" + platform() + "/libeveryui_qt.so on the class " +
        "path (add everyui-qt-jvm-natives-" + platform() + ", or build it with sbt-everyui's EveryUIQtJvmPlugin), and no " +
        "-Deveryui.qt.lib");
    }
    String cache = System.getenv("XDG_CACHE_HOME");
    Path base = cache != null && !cache.isEmpty() ? Paths.get(cache) : Paths.get(System.getProperty("user.home"), ".cache");
    directory = base.resolve("everyui-qt").resolve(hash(core));
    copied = true;
    write(directory.resolve("libeveryui_qt.so"), core);
    return directory;
  }

  private static void extract(String name, Path dir) {
    byte[] bytes = resource(name);
    if (bytes != null) write(dir.resolve("lib" + name + ".so"), bytes);
  }

  private static byte[] resource(String name) {
    try (InputStream in = QtLibrary.class.getResourceAsStream("/native/" + platform() + "/lib" + name + ".so")) {
      return in == null ? null : in.readAllBytes();
    } catch (IOException e) {
      throw new IllegalStateException("EveryUI's Qt layer could not be read from the class path", e);
    }
  }

  // the file at `file` made `bytes`, unless it is already: written beside it and moved into place, so a second process
  // copying it out at once never loads half a file
  private static void write(Path file, byte[] bytes) {
    try {
      if (Files.isRegularFile(file) && Arrays.equals(Files.readAllBytes(file), bytes)) return;
      Files.createDirectories(file.getParent());
      Path temp = Files.createTempFile(file.getParent(), "lib", ".so.part");
      Files.write(temp, bytes);
      Files.move(temp, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
    } catch (IOException e) {
      throw new IllegalStateException("EveryUI's Qt layer could not be copied out to " + file, e);
    }
  }

  private static String hash(byte[] bytes) {
    try {
      return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes), 0, 8);
    } catch (NoSuchAlgorithmException e) {
      throw new IllegalStateException(e);
    }
  }
}
