package everyui.tray

import java.nio.ByteBuffer
import scala.scalanative.unsafe.*
import scala.scalanative.unsigned.*

/** The bus's Unix socket as DBusConnection (the JavaFX desktop's, compiled here unchanged) speaks over it, on Scala
  * Native: a POSIX socket, read with a call the collector does not wait on (the reading thread sits in it). */
final class DBusSocket private (fd: CInt) {
  @volatile private var closed = false

  /** Bytes read into `b`, how many; below 0 where the other end has closed. */
  def read(b: ByteBuffer): Int = {
    val want = b.remaining
    val into = new Array[Byte](math.max(1, want))
    val n = DBusSocket.Posix.read(fd, into.at(0), want.toCSize).toInt
    if (n <= 0) -1
    else {
      b.put(into, 0, n)
      n
    }
  }

  def write(b: ByteBuffer): Int = {
    val out = new Array[Byte](math.max(1, b.remaining))
    val count = b.remaining
    b.duplicate().get(out, 0, count)
    val n = DBusSocket.Posix.write(fd, out.at(0), count.toCSize).toInt
    if (n < 0) throw new java.io.IOException("the bus's socket refused a write")
    b.position(b.position() + n)
    n
  }

  def close(): Unit = if (!closed) {
    closed = true
    DBusSocket.Posix.shutdown(fd, 2)
    DBusSocket.Posix.close(fd)
  }
}

object DBusSocket {
  /** Connected to the Unix socket at `path`; throws where it cannot be. */
  def open(path: String): DBusSocket = {
    val fd = Posix.socket(1, 1 | 524288, 0)   // AF_UNIX, SOCK_STREAM | SOCK_CLOEXEC: never a window this one opens
    if (fd < 0) throw new java.io.IOException("no socket for " + path)
    val address = stackalloc[Byte](110)   // struct sockaddr_un: the family, then the path
    var i = 0
    while (i < 110) {
      address(i) = 0.toByte
      i += 1
    }
    address(0) = 1.toByte                 // AF_UNIX, little-endian
    val bytes = path.getBytes("UTF-8")
    if (bytes.length > 107) throw new java.io.IOException("a socket path too long: " + path)
    i = 0
    while (i < bytes.length) {
      address(2 + i) = bytes(i)
      i += 1
    }
    if (Posix.connect(fd, address, (2 + bytes.length + 1).toUInt) != 0) {
      Posix.close(fd)
      throw new java.io.IOException("cannot connect to " + path)
    }
    new DBusSocket(fd)
  }

  @extern private[tray] object Posix {
    def socket(domain: CInt, kind: CInt, protocol: CInt): CInt = extern
    def connect(fd: CInt, address: Ptr[Byte], length: CUnsignedInt): CInt = extern
    @blocking def read(fd: CInt, buffer: Ptr[Byte], count: CSize): CSSize = extern
    @blocking def write(fd: CInt, buffer: Ptr[Byte], count: CSize): CSSize = extern
    def shutdown(fd: CInt, how: CInt): CInt = extern
    def close(fd: CInt): CInt = extern
  }
}
