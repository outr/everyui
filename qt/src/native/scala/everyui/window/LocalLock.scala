package everyui.window

import scala.scalanative.unsafe.*
import scala.scalanative.unsigned.*

/** The lock file and the Unix socket `WindowLock` chooses the primary with, on Scala Native: `flock` on the file, which
  * the system lets go however the process ends, and a POSIX socket. */
private[window] object LocalLock {
  private var fd: CInt = -1
  private var held = false

  private def opened(file: String): CInt = {
    if (fd < 0) fd = Zone.acquire { implicit z => Posix.open(toCString(file), 64 | 2 | 524288, 384) }   // O_CREAT | O_RDWR | O_CLOEXEC, 0600
    fd
  }

  /** Whether this process holds the lock on `file` now, taken where it was free. */
  def tryLock(file: String): Boolean = synchronized {
    if (!held) held = opened(file) >= 0 && Posix.flock(fd, 2 | 4) == 0   // LOCK_EX | LOCK_NB
    held
  }

  /** The lock on `file` waited for on a thread of its own, `got` told once this process holds it. */
  def await(file: String, got: () => Unit): Unit = {
    val t = new Thread(() => {
      everyui.qt.Os.nameThread("everyui-lock")
      val f = synchronized(opened(file))
      if (f >= 0 && Posix.flockWait(f, 2) == 0) {
        synchronized { held = true }
        got()
      }
    }, "everyui-window-lock")
    t.setDaemon(true)
    t.start()
  }

  /** Each line said to the socket at `path` answered with `answer`'s, on a thread of its own. */
  def serve(path: String, answer: String => String): Unit = {
    Zone.acquire { implicit z => Posix.unlink(toCString(path)) }
    val server = Posix.socket(1, 1 | 524288, 0)   // AF_UNIX, SOCK_STREAM | SOCK_CLOEXEC
    val bound = server >= 0 && address(path)((a, n) => Posix.bind(server, a, n)) == 0 && Posix.listen(server, 8) == 0
    if (bound) {
      val t = new Thread(() => {
        everyui.qt.Os.nameThread("everyui-window")
        var going = true
        while (going) {
          val c = Posix.accept(server, null, null)
          if (c < 0) going = false
          else {
            try write(c, answer(readLine(c)) + "\n")
            finally Posix.close(c)
          }
        }
      }, "everyui-window-socket")
      t.setDaemon(true)
      t.start()
    }
  }

  /** `line` said to the socket at `path`, and its answer; None where nothing answers there. */
  def ask(path: String, line: String): Option[String] = {
    val c = Posix.socket(1, 1 | 524288, 0)
    if (c < 0) None
    else try {
      if (address(path)((a, n) => Posix.connect(c, a, n)) != 0) None
      else {
        write(c, line + "\n")
        Some(readLine(c))
      }
    }
    finally Posix.close(c)
  }

  // struct sockaddr_un for `path`: the family, then the path
  private def address(path: String)(f: (Ptr[Byte], CUnsignedInt) => CInt): CInt = {
    val bytes = path.getBytes("UTF-8")
    if (bytes.length > 107) -1
    else {
      val a = stackalloc[Byte](110)
      var i = 0
      while (i < 110) {
        a(i) = 0.toByte
        i += 1
      }
      a(0) = 1.toByte   // AF_UNIX, little-endian
      i = 0
      while (i < bytes.length) {
        a(2 + i) = bytes(i)
        i += 1
      }
      f(a, (2 + bytes.length + 1).toUInt)
    }
  }

  private def write(c: CInt, s: String): Unit = {
    val bytes = s.getBytes("UTF-8")
    var at = 0
    while (at < bytes.length) {
      val n = Posix.write(c, bytes.at(at), (bytes.length - at).toCSize).toInt
      at = if (n <= 0) bytes.length else at + n
    }
  }

  private def readLine(c: CInt): String = {
    val out = new java.io.ByteArrayOutputStream
    val one = new Array[Byte](1)
    var done = false
    while (!done) {
      if (Posix.read(c, one.at(0), 1.toCSize).toInt <= 0 || one(0) == '\n'.toByte) done = true
      else out.write(one(0).toInt)
    }
    new String(out.toByteArray, "UTF-8")
  }

  @extern private object Posix {
    def open(path: CString, flags: CInt, mode: CInt): CInt = extern
    def flock(fd: CInt, operation: CInt): CInt = extern
    @blocking @name("flock") def flockWait(fd: CInt, operation: CInt): CInt = extern
    def unlink(path: CString): CInt = extern
    def socket(domain: CInt, kind: CInt, protocol: CInt): CInt = extern
    def bind(fd: CInt, address: Ptr[Byte], length: CUnsignedInt): CInt = extern
    def listen(fd: CInt, backlog: CInt): CInt = extern
    @blocking def accept(fd: CInt, address: Ptr[Byte], length: Ptr[CUnsignedInt]): CInt = extern
    @blocking def connect(fd: CInt, address: Ptr[Byte], length: CUnsignedInt): CInt = extern
    @blocking def read(fd: CInt, buffer: Ptr[Byte], count: CSize): CSSize = extern
    @blocking def write(fd: CInt, buffer: Ptr[Byte], count: CSize): CSSize = extern
    def close(fd: CInt): CInt = extern
  }
}
