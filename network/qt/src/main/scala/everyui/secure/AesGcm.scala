package everyui.secure

/** AES-256 in GCM with a 96-bit nonce and a 128-bit tag (NIST SP 800-38D), in plain Scala, for Scala Native (the Qt
  * backend), which has no javax.crypto. Plain Scala rather than OpenSSL's EVP, which Qt only loads at run time for its
  * TLS (and libcurl may be GnuTLS's on Debian, Schannel's on Windows, Secure Transport's on macOS): this is the same on
  * every system the backend builds for, links nothing, and is checked against the specification's known answers on the
  * JVM and on Scala Native alike (AesGcmSpec).
  *
  * The cipher is the 32-bit table form (FIPS-197's, as OpenSSL's portable C has it), the hash Shoup's 4-bit tables (as
  * mbed TLS's portable C): fast enough for a group's state of 2 MB in tens of milliseconds, but its table look-ups are
  * not constant in time, which a process sharing the CPU's caches could in principle time. What it guards here is bytes
  * at rest on the person's own machine, under a key that never leaves the process.
  *
  * `seal` answers the nonce, the ciphertext and the tag in one array; `open` takes them back to the plaintext, checking
  * the tag before anything is decrypted, and throws (SecureKeyException) where it does not match. */
object AesGcm {
  private val sbox: Array[Int] = {
    // FIPS-197's S-box, made as it is defined: the inverse in GF(2^8) through the field's generator 3, then the affine
    // transform
    val s = new Array[Int](256)
    var p = 1
    var q = 1
    var first = true
    while (first || p != 1) {
      first = false
      p = (p ^ (p << 1) ^ (if ((p & 0x80) != 0) 0x1b else 0)) & 0xff
      q = (q ^ (q << 1)) & 0xff
      q = (q ^ (q << 2)) & 0xff
      q = (q ^ (q << 4)) & 0xff
      if ((q & 0x80) != 0) q ^= 0x09
      val x = q ^ rotl8(q, 1) ^ rotl8(q, 2) ^ rotl8(q, 3) ^ rotl8(q, 4)
      s(p) = (x ^ 0x63) & 0xff
    }
    s(0) = 0x63
    s
  }

  private def rotl8(x: Int, n: Int): Int = ((x << n) | (x >>> (8 - n))) & 0xff
  private def xtime(x: Int): Int = ((x << 1) ^ (if ((x & 0x80) != 0) 0x1b else 0)) & 0xff

  // the round tables: te0(a) is S[a] times the column (2, 1, 1, 3); te1, te2 and te3 it turned a byte at a time
  private val te0 = new Array[Int](256)
  private val te1 = new Array[Int](256)
  private val te2 = new Array[Int](256)
  private val te3 = new Array[Int](256)
  locally {
    var a = 0
    while (a < 256) {
      val s = sbox(a)
      val s2 = xtime(s)
      val s3 = s2 ^ s
      te0(a) = (s2 << 24) | (s << 16) | (s << 8) | s3
      te1(a) = (s3 << 24) | (s2 << 16) | (s << 8) | s
      te2(a) = (s << 24) | (s3 << 16) | (s2 << 8) | s
      te3(a) = (s << 24) | (s << 16) | (s3 << 8) | s2
      a += 1
    }
  }

  // the reduction of a nibble shifted out of the hash's product (mbed TLS's last4)
  private val last4: Array[Long] = Array(0x0000L, 0x1c20L, 0x3840L, 0x2460L, 0x7080L, 0x6ca0L, 0x48c0L, 0x54e0L,
    0xe100L, 0xfd20L, 0xd940L, 0xc560L, 0x9180L, 0x8da0L, 0xa9c0L, 0xb5e0L)

  private val Rounds = 14

  /** `plaintext` sealed under `key` (32 bytes) with `nonce` (12 bytes) and `aad` authenticated with it: the nonce,
    * the ciphertext and the tag. */
  def seal(key: Array[Byte], nonce: Array[Byte], plaintext: Array[Byte], aad: Array[Byte]): Array[Byte] = {
    checked(key, nonce)
    val rk = expand(key)
    val out = new Array[Byte](12 + plaintext.length + 16)
    System.arraycopy(nonce, 0, out, 0, 12)
    ctr(rk, nonce, plaintext, 0, plaintext.length, out, 12)
    val tag = tagOf(rk, nonce, aad, out, 12, plaintext.length)
    System.arraycopy(tag, 0, out, 12 + plaintext.length, 16)
    out
  }

  def seal(key: Array[Byte], nonce: Array[Byte], plaintext: Array[Byte]): Array[Byte] =
    seal(key, nonce, plaintext, Array.emptyByteArray)

  /** The plaintext `box` (the nonce, the ciphertext and the tag) holds under `key` with `aad`; throws where the tag
    * does not match. */
  def open(key: Array[Byte], box: Array[Byte], aad: Array[Byte]): Array[Byte] = {
    if (key.length != 32) throw new IllegalArgumentException("AES-256 takes a 32-byte key")
    if (box.length < 28) throw new SecureKeyException("Not sealed bytes: shorter than a nonce and a tag")
    val rk = expand(key)
    val nonce = java.util.Arrays.copyOfRange(box, 0, 12)
    val n = box.length - 28
    val tag = tagOf(rk, nonce, aad, box, 12, n)
    var diff = 0
    var i = 0
    while (i < 16) {
      diff |= (tag(i) ^ box(12 + n + i)) & 0xff
      i += 1
    }
    if (diff != 0) throw new SecureKeyException("The bytes do not open: sealed under another key, changed, or cut short")
    val out = new Array[Byte](n)
    ctr(rk, nonce, box, 12, n, out, 0)
    out
  }

  def open(key: Array[Byte], box: Array[Byte]): Array[Byte] = open(key, box, Array.emptyByteArray)

  /** One block (16 bytes) enciphered under `key` (32 bytes): FIPS-197's AES-256. */
  def block(key: Array[Byte], in: Array[Byte]): Array[Byte] = {
    if (key.length != 32) throw new IllegalArgumentException("AES-256 takes a 32-byte key")
    val out = new Array[Byte](16)
    encrypt(expand(key), in, 0, out, 0)
    out
  }

  private def checked(key: Array[Byte], nonce: Array[Byte]): Unit = {
    if (key.length != 32) throw new IllegalArgumentException("AES-256 takes a 32-byte key")
    if (nonce.length != 12) throw new IllegalArgumentException("GCM here takes a 12-byte nonce")
  }

  private def word(b: Array[Byte], at: Int): Int =
    ((b(at) & 0xff) << 24) | ((b(at + 1) & 0xff) << 16) | ((b(at + 2) & 0xff) << 8) | (b(at + 3) & 0xff)

  private def put(w: Int, b: Array[Byte], at: Int): Unit = {
    b(at) = (w >>> 24).toByte
    b(at + 1) = (w >>> 16).toByte
    b(at + 2) = (w >>> 8).toByte
    b(at + 3) = w.toByte
  }

  private def subWord(w: Int): Int =
    (sbox(w >>> 24) << 24) | (sbox((w >>> 16) & 0xff) << 16) | (sbox((w >>> 8) & 0xff) << 8) | sbox(w & 0xff)

  // the 60 words of AES-256's key schedule
  private def expand(key: Array[Byte]): Array[Int] = {
    val w = new Array[Int](4 * (Rounds + 1))
    var i = 0
    while (i < 8) {
      w(i) = word(key, 4 * i)
      i += 1
    }
    var rcon = 1
    while (i < w.length) {
      var t = w(i - 1)
      if (i % 8 == 0) {
        t = subWord((t << 8) | (t >>> 24)) ^ (rcon << 24)
        rcon = xtime(rcon)
      }
      else if (i % 8 == 4) t = subWord(t)
      w(i) = w(i - 8) ^ t
      i += 1
    }
    w
  }

  // one block of `in` at `from` enciphered into `out` at `to`
  private def encrypt(rk: Array[Int], in: Array[Byte], from: Int, out: Array[Byte], to: Int): Unit = {
    var s0 = word(in, from) ^ rk(0)
    var s1 = word(in, from + 4) ^ rk(1)
    var s2 = word(in, from + 8) ^ rk(2)
    var s3 = word(in, from + 12) ^ rk(3)
    var r = 1
    while (r < Rounds) {
      val k = 4 * r
      val t0 = te0(s0 >>> 24) ^ te1((s1 >>> 16) & 0xff) ^ te2((s2 >>> 8) & 0xff) ^ te3(s3 & 0xff) ^ rk(k)
      val t1 = te0(s1 >>> 24) ^ te1((s2 >>> 16) & 0xff) ^ te2((s3 >>> 8) & 0xff) ^ te3(s0 & 0xff) ^ rk(k + 1)
      val t2 = te0(s2 >>> 24) ^ te1((s3 >>> 16) & 0xff) ^ te2((s0 >>> 8) & 0xff) ^ te3(s1 & 0xff) ^ rk(k + 2)
      val t3 = te0(s3 >>> 24) ^ te1((s0 >>> 16) & 0xff) ^ te2((s1 >>> 8) & 0xff) ^ te3(s2 & 0xff) ^ rk(k + 3)
      s0 = t0
      s1 = t1
      s2 = t2
      s3 = t3
      r += 1
    }
    val k = 4 * Rounds
    put(((sbox(s0 >>> 24) << 24) | (sbox((s1 >>> 16) & 0xff) << 16) | (sbox((s2 >>> 8) & 0xff) << 8) | sbox(s3 & 0xff)) ^ rk(k), out, to)
    put(((sbox(s1 >>> 24) << 24) | (sbox((s2 >>> 16) & 0xff) << 16) | (sbox((s3 >>> 8) & 0xff) << 8) | sbox(s0 & 0xff)) ^ rk(k + 1), out, to + 4)
    put(((sbox(s2 >>> 24) << 24) | (sbox((s3 >>> 16) & 0xff) << 16) | (sbox((s0 >>> 8) & 0xff) << 8) | sbox(s1 & 0xff)) ^ rk(k + 2), out, to + 8)
    put(((sbox(s3 >>> 24) << 24) | (sbox((s0 >>> 16) & 0xff) << 16) | (sbox((s1 >>> 8) & 0xff) << 8) | sbox(s2 & 0xff)) ^ rk(k + 3), out, to + 12)
  }

  // `n` bytes of `in` at `from` XORed with the key stream into `out` at `to`, the counter starting at 2 (the nonce's
  // block numbered 1 is the tag's)
  private def ctr(rk: Array[Int], nonce: Array[Byte], in: Array[Byte], from: Int, n: Int, out: Array[Byte], to: Int): Unit = {
    val counter = new Array[Byte](16)
    System.arraycopy(nonce, 0, counter, 0, 12)
    val stream = new Array[Byte](16)
    var c = 2
    var done = 0
    while (done < n) {
      put(c, counter, 12)
      encrypt(rk, counter, 0, stream, 0)
      val m = math.min(16, n - done)
      var i = 0
      while (i < m) {
        out(to + done + i) = (in(from + done + i) ^ stream(i)).toByte
        i += 1
      }
      done += m
      c += 1
    }
  }

  // the tag: GHASH of the authenticated data and the ciphertext (`n` bytes of `c` at `from`) and their lengths, under
  // H = E(0), XORed with E(nonce || 1)
  private def tagOf(rk: Array[Int], nonce: Array[Byte], aad: Array[Byte], c: Array[Byte], from: Int, n: Int): Array[Byte] = {
    val h = new Array[Byte](16)
    encrypt(rk, new Array[Byte](16), 0, h, 0)
    val hh = new Array[Long](16)
    val hl = new Array[Long](16)
    tables(h, hh, hl)
    val x = new Array[Byte](16)
    absorb(x, aad, 0, aad.length, hh, hl)
    absorb(x, c, from, n, hh, hl)
    val lengths = new Array[Byte](16)
    putLong(aad.length.toLong * 8L, lengths, 0)
    putLong(n.toLong * 8L, lengths, 8)
    absorb(x, lengths, 0, 16, hh, hl)
    val j0 = new Array[Byte](16)
    System.arraycopy(nonce, 0, j0, 0, 12)
    j0(15) = 1
    val e = new Array[Byte](16)
    encrypt(rk, j0, 0, e, 0)
    var i = 0
    while (i < 16) {
      x(i) = (x(i) ^ e(i)).toByte
      i += 1
    }
    x
  }

  private def getLong(b: Array[Byte], at: Int): Long =
    ((word(b, at).toLong & 0xffffffffL) << 32) | (word(b, at + 4).toLong & 0xffffffffL)

  private def putLong(v: Long, b: Array[Byte], at: Int): Unit = {
    put((v >>> 32).toInt, b, at)
    put(v.toInt, b, at + 4)
  }

  // the multiples of H by every nibble, in GCM's reflected order
  private def tables(h: Array[Byte], hh: Array[Long], hl: Array[Long]): Unit = {
    var vh = getLong(h, 0)
    var vl = getLong(h, 8)
    hh(8) = vh
    hl(8) = vl
    var i = 4
    while (i > 0) {
      val t = (vl & 1L) * 0xe1000000L
      vl = (vh << 63) | (vl >>> 1)
      vh = (vh >>> 1) ^ (t << 32)
      hh(i) = vh
      hl(i) = vl
      i >>= 1
    }
    i = 2
    while (i <= 8) {
      vh = hh(i)
      vl = hl(i)
      var j = 1
      while (j < i) {
        hh(i + j) = vh ^ hh(j)
        hl(i + j) = vl ^ hl(j)
        j += 1
      }
      i *= 2
    }
  }

  // `n` bytes of `in` at `from` hashed into `x`, sixteen at a time, the last block filled out with zeros
  private def absorb(x: Array[Byte], in: Array[Byte], from: Int, n: Int, hh: Array[Long], hl: Array[Long]): Unit = {
    var done = 0
    while (done < n) {
      val m = math.min(16, n - done)
      var i = 0
      while (i < m) {
        x(i) = (x(i) ^ in(from + done + i)).toByte
        i += 1
      }
      multiply(x, hh, hl)
      done += m
    }
  }

  // x times H in GF(2^128), in place
  private def multiply(x: Array[Byte], hh: Array[Long], hl: Array[Long]): Unit = {
    var lo = x(15) & 0xf
    var zh = hh(lo)
    var zl = hl(lo)
    var i = 15
    while (i >= 0) {
      lo = x(i) & 0xf
      val hi = (x(i) >> 4) & 0xf
      if (i != 15) {
        val low = (zl & 0xf).toInt
        zl = (zh << 60) | (zl >>> 4)
        zh = zh >>> 4
        zh ^= last4(low) << 48
        zh ^= hh(lo)
        zl ^= hl(lo)
      }
      val rem = (zl & 0xf).toInt
      zl = (zh << 60) | (zl >>> 4)
      zh = zh >>> 4
      zh ^= last4(rem) << 48
      zh ^= hh(hi)
      zl ^= hl(hi)
      i -= 1
    }
    putLong(zh, x, 0)
    putLong(zl, x, 8)
  }
}
