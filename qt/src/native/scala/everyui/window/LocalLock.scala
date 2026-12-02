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

  /** Each line said to the socket at `path` answered with `answer`'s, on a thread of its own; `answered` told the line
    * and its answer once the answer is written (never where the one who asked has gone: the write fails, with no
    * SIGPIPE). */
  def serve(path: String, answer: String => String, answered: (String, String) => Unit): Unit = {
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
            try {
              val line = readLine(c)
              val said = answer(line)
              if (sent(c, said + "\n")) answered(line, said)
            }
            finally Posix.close(c)
          }
        }
      }, "everyui-window-socket")
      t.setDaemon(true)
      t.start()
    }
  }

  /** `line` said to the socket at `path`, and its answer, waited for `waitMillis` at most: None where nothing listens
    * there, "" where it was heard but no answer came in time. */
  def ask(path: String, line: String, waitMillis: Long): Option[String] = {
    val c = Posix.socket(1, 1 | 524288, 0)
    if (c < 0) None
    else try {
      if (address(path)((a, n) => Posix.connect(c, a, n)) != 0) None
      else {
        write(c, line + "\n")
        Some(readLine(c, System.nanoTime() + waitMillis * 1000000L))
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

  // `s` written to `c` whole, without SIGPIPE where the other end has gone (MSG_NOSIGNAL): whether it was
  private def sent(c: CInt, s: String): Boolean = {
    val bytes = s.getBytes("UTF-8")
    var at = 0
    var ok = true
    while (ok && at < bytes.length) {
      val n = Posix.send(c, bytes.at(at), (bytes.length - at).toCSize, 0x4000).toInt
      if (n <= 0) ok = false else at += n
    }
    ok
  }

  // a line read, waited for until `deadline` (System.nanoTime) where there is one; what came by then where it ends first
  private def readLine(c: CInt, deadline: Long = -1L): String = {
    val out = new java.io.ByteArrayOutputStream
    val one = new Array[Byte](1)
    var done = false
    while (!done) {
      if (deadline >= 0L && !readable(c, deadline)) done = true
      else if (Posix.read(c, one.at(0), 1.toCSize).toInt <= 0 || one(0) == '\n'.toByte) done = true
      else out.write(one(0).toInt)
    }
    new String(out.toByteArray, "UTF-8")
  }

  // whether `c` has something to read (or has ended) before `deadline`: poll(2), a struct pollfd of the descriptor,
  // POLLIN, and what came back
  private def readable(c: CInt, deadline: Long): Boolean = {
    val fds = stackalloc[Byte](8)
    !(fds.asInstanceOf[Ptr[CInt]]) = c
    !((fds + 4).asInstanceOf[Ptr[CShort]]) = 1.toShort   // POLLIN
    !((fds + 6).asInstanceOf[Ptr[CShort]]) = 0.toShort
    var answer = 0
    var going = true
    while (going) {
      val left = (deadline - System.nanoTime()) / 1000000L
      if (left <= 0L) going = false
      else {
        answer = Posix.poll(fds, 1.toUSize, math.min(left, 1000L).toInt)
        // again on none yet, and on an interrupted wait (-1, EINTR: a collection's signal)
        if (answer > 0) going = false
      }
    }
    answer > 0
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
    @blocking def send(fd: CInt, buffer: Ptr[Byte], count: CSize, flags: CInt): CSSize = extern
    @blocking def poll(fds: Ptr[Byte], count: CSize, timeout: CInt): CInt = extern
  }
}
