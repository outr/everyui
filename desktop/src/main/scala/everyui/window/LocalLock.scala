package everyui.window

import java.io.File
import java.net.{StandardProtocolFamily, UnixDomainSocketAddress}
import java.nio.ByteBuffer
import java.nio.channels.{FileChannel, FileLock, ServerSocketChannel, SocketChannel}
import java.nio.charset.StandardCharsets
import java.nio.file.{Paths, StandardOpenOption}

/** The lock file and the Unix socket `WindowLock` chooses the primary with: here the JDK's file lock and its Unix
  * domain sockets; the Qt backend, on Scala Native, has its own over POSIX calls. A lock is held until the process
  * ends, which lets it go however it ends. */
private[window] object LocalLock {
  private var channel: FileChannel = null
  private var held: FileLock = null

  private def opened(file: String): FileChannel = {
    if (channel == null) channel = FileChannel.open(Paths.get(file), StandardOpenOption.CREATE, StandardOpenOption.WRITE)
    channel
  }

  /** Whether this process holds the lock on `file` now, taken where it was free. */
  def tryLock(file: String): Boolean = synchronized {
    if (held == null) held = try opened(file).tryLock() catch { case _: java.io.IOException => null }
    held != null
  }

  /** The lock on `file` waited for on a thread of its own, `got` told once this process holds it. */
  def await(file: String, got: () => Unit): Unit = {
    val t = new Thread(() => {
      val lock = try opened(file).lock() catch { case _: Exception => null }
      if (lock != null) {
        synchronized { held = lock }
        got()
      }
    }, "everyui-window-lock")
    t.setDaemon(true)
    t.start()
  }

  /** Each line said to the socket at `path` answered with `answer`'s, on a thread of its own; `answered` told the line
    * and its answer once the answer is written (never where the one who asked has gone: the write fails). */
  def serve(path: String, answer: String => String, answered: (String, String) => Unit): Unit = {
    new File(path).delete()
    val server = ServerSocketChannel.open(StandardProtocolFamily.UNIX)
    server.bind(UnixDomainSocketAddress.of(path))
    val t = new Thread(() => {
      while (server.isOpen) {
        val c = try server.accept() catch { case _: java.io.IOException => null }
        if (c != null) try {
          val line = readLine(c)
          val said = answer(line)
          write(c, said + "\n")
          answered(line, said)
        }
        catch { case _: java.io.IOException => () }
        finally c.close()
      }
    }, "everyui-window-socket")
    t.setDaemon(true)
    t.start()
  }

  /** `line` said to the socket at `path`, and its answer, waited for `waitMillis` at most: None where nothing listens
    * there, "" where it was heard but no answer came in time. */
  def ask(path: String, line: String, waitMillis: Long): Option[String] =
    try {
      val c = SocketChannel.open(StandardProtocolFamily.UNIX)
      try {
        c.connect(UnixDomainSocketAddress.of(path))
        write(c, line + "\n")
        c.configureBlocking(false)
        val selector = java.nio.channels.Selector.open()
        try {
          c.register(selector, java.nio.channels.SelectionKey.OP_READ)
          Some(readLine(c, selector, System.nanoTime() + waitMillis * 1000000L))
        }
        finally selector.close()
      }
      finally c.close()
    }
    catch { case _: java.io.IOException => None }

  // a line read without blocking, waited for until `deadline` (System.nanoTime), what came by then where it ends first
  private def readLine(c: SocketChannel, selector: java.nio.channels.Selector, deadline: Long): String = {
    val out = new java.io.ByteArrayOutputStream
    val one = ByteBuffer.allocate(1)
    var done = false
    while (!done) {
      one.clear()
      val n = c.read(one)
      if (n < 0) done = true
      else if (n == 0) {
        val left = (deadline - System.nanoTime()) / 1000000L
        if (left <= 0) done = true
        else {
          selector.select(left)
          selector.selectedKeys().clear()
        }
      }
      else if (one.get(0) == '\n'.toByte) done = true
      else out.write(one.get(0).toInt)
    }
    new String(out.toByteArray, StandardCharsets.UTF_8)
  }

  private def write(c: SocketChannel, s: String): Unit = {
    val b = ByteBuffer.wrap(s.getBytes(StandardCharsets.UTF_8))
    while (b.hasRemaining) c.write(b)
  }

  private def readLine(c: SocketChannel): String = {
    val out = new java.io.ByteArrayOutputStream
    val one = ByteBuffer.allocate(1)
    var done = false
    while (!done) {
      one.clear()
      if (c.read(one) <= 0) done = true
      else if (one.get(0) == '\n'.toByte) done = true
      else out.write(one.get(0).toInt)
    }
    new String(out.toByteArray, StandardCharsets.UTF_8)
  }
}
