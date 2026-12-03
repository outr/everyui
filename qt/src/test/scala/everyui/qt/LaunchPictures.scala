package everyui.qt

import java.io.{ByteArrayOutputStream, DataOutputStream, File}

/** Pictures as an app's are at its launch (people's faces, cached on its disk): `count` PNG files of `size` by `size`
  * pixels, each of its own colours with a grain over them (so each decodes as a photograph does, not as a flat colour
  * squeezed to nothing), written into `dir` as `p01.png`, `p02.png`... once. Written here, by plain Scala (a PNG of
  * rows deflated), as both editions' specs run it. */
object LaunchPictures {
  def write(dir: File, count: Int, size: Int): File = {
    dir.mkdirs()
    (1 to count).foreach { i =>
      val f = new File(dir, "p" + (if (i < 10) "0" else "") + i.toString + ".png")
      if (!f.isFile) java.nio.file.Files.write(f.toPath, png(i, size))
    }
    dir
  }

  private def png(seed: Int, size: Int): Array[Byte] = {
    val random = new scala.util.Random(seed.toLong)
    val (r, g, b) = (random.nextInt(200), random.nextInt(200), random.nextInt(200))
    // each row a filter byte (none) and its pixels, red, green and blue
    val raw = new Array[Byte](size * (1 + size * 3))
    var y = 0
    while (y < size) {
      val row = y * (1 + size * 3)
      var x = 0
      while (x < size) {
        val at = row + 1 + x * 3
        raw(at) = (r + x * 55 / size + random.nextInt(16)).toByte
        raw(at + 1) = (g + y * 55 / size + random.nextInt(16)).toByte
        raw(at + 2) = (b + random.nextInt(16)).toByte
        x += 1
      }
      y += 1
    }
    val deflater = new java.util.zip.Deflater(6)
    deflater.setInput(raw)
    deflater.finish()
    val packed = new ByteArrayOutputStream()
    val buffer = new Array[Byte](65536)
    while (!deflater.finished()) packed.write(buffer, 0, deflater.deflate(buffer))
    deflater.end()
    val out = new ByteArrayOutputStream()
    out.write(Array(0x89, 'P', 'N', 'G', 0x0d, 0x0a, 0x1a, 0x0a).map(_.toByte))
    val header = new ByteArrayOutputStream()
    val h = new DataOutputStream(header)
    h.writeInt(size)
    h.writeInt(size)
    h.write(Array[Byte](8, 2, 0, 0, 0))   // 8 bits, RGB, deflate, no filter method, no interlace
    chunk(out, "IHDR", header.toByteArray)
    chunk(out, "IDAT", packed.toByteArray)
    chunk(out, "IEND", Array.emptyByteArray)
    out.toByteArray
  }

  private def chunk(out: ByteArrayOutputStream, kind: String, data: Array[Byte]): Unit = {
    val d = new DataOutputStream(out)
    d.writeInt(data.length)
    val tagged = kind.getBytes("US-ASCII") ++ data
    d.write(tagged)
    val crc = new java.util.zip.CRC32()
    crc.update(tagged)
    d.writeInt(crc.getValue.toInt)
  }
}
