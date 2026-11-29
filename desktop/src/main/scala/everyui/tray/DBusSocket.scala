package everyui.tray

import java.net.{StandardProtocolFamily, UnixDomainSocketAddress}
import java.nio.ByteBuffer
import java.nio.channels.SocketChannel

/** The bus's Unix socket as DBusConnection speaks over it: bytes read and written, and closed. Here the JDK's
  * SocketChannel; the Qt backend, on Scala Native, has its own over POSIX sockets. */
final class DBusSocket private (channel: SocketChannel) {
  /** Bytes read into `b`, how many; below 0 where the other end has closed. */
  def read(b: ByteBuffer): Int = channel.read(b)
  def write(b: ByteBuffer): Int = channel.write(b)
  def close(): Unit = channel.close()
}

object DBusSocket {
  /** Connected to the Unix socket at `path`; throws where it cannot be. */
  def open(path: String): DBusSocket = {
    val channel = SocketChannel.open(StandardProtocolFamily.UNIX)
    channel.connect(UnixDomainSocketAddress.of(path))
    new DBusSocket(channel)
  }
}
