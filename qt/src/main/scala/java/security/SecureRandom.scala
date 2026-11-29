package java.security

import scala.scalanative.unsafe.*
import scala.scalanative.unsigned.*

/** `java.security.SecureRandom`, which Scala Native's javalib lacks (`UUID.randomUUID` needs it: the durable socket's
  * client id): the kernel's random bytes (getrandom(2)), as the JDK's default reads them on Linux. */
class SecureRandom extends java.util.Random(0L) {
  override def nextBytes(bytes: Array[Byte]): Unit = if (bytes.nonEmpty) {
    var filled = 0
    while (filled < bytes.length) {
      val n = Kernel.getrandom(bytes.at(filled), (bytes.length - filled).toCSize, 0.toUInt)
      if (n > 0) filled += n.toInt
    }
  }

  override protected def next(bits: Int): Int = {
    val four = new Array[Byte](4)
    nextBytes(four)
    val v = ((four(0) & 0xff) << 24) | ((four(1) & 0xff) << 16) | ((four(2) & 0xff) << 8) | (four(3) & 0xff)
    v >>> (32 - bits)
  }
}

// the kernel's call, as libc names it
@extern private object Kernel {
  def getrandom(buffer: Ptr[Byte], length: CSize, flags: CUnsignedInt): CSSize = extern
}
