package everyui.sbt

import java.io.File
import java.nio.ByteOrder

/** What a 64-bit little-endian ELF file (x86-64, aarch64) says of its dynamic linking, read from its program headers
  * alone, so no binutils is needed: the libraries it needs (DT_NEEDED), its own name (DT_SONAME) and where it looks for
  * them (DT_RPATH, DT_RUNPATH). The Qt bundle (QtBundle) follows these to take Qt's libraries it needs and no others,
  * and checks the paths it links with. */
object Elf {
  /** A file's dynamic section, as far as the bundle reads it. */
  final case class Dynamic(needed: Seq[String], soname: Option[String], rpath: Option[String], runpath: Option[String])

  private val PtLoad = 1
  private val PtDynamic = 2
  private val DtNeeded = 1L
  private val DtStrtab = 5L
  private val DtSoname = 14L
  private val DtRpath = 15L
  private val DtRunpath = 29L

  /** Whether `file` begins as an ELF file does. */
  def is(file: File): Boolean = file.isFile && file.length() > 64 && {
    val in = new java.io.FileInputStream(file)
    try {
      val magic = in.readNBytes(4)
      magic.length == 4 && magic(0) == 0x7f && magic(1) == 'E' && magic(2) == 'L' && magic(3) == 'F'
    } finally in.close()
  }

  /** `file`'s dynamic section; None where it is not a 64-bit little-endian ELF file or has none (a static one). */
  def dynamic(file: File): Option[Dynamic] = {
    if (!is(file)) return None
    val channel = java.nio.channels.FileChannel.open(file.toPath)
    val b = try channel.map(java.nio.channels.FileChannel.MapMode.READ_ONLY, 0, channel.size()).order(ByteOrder.LITTLE_ENDIAN)
      finally channel.close()
    if (b.get(4) != 2 || b.get(5) != 1) return None   // ELFCLASS64, ELFDATA2LSB
    val phoff = b.getLong(0x20)
    val phentsize = b.getShort(0x36) & 0xffff
    val phnum = b.getShort(0x38) & 0xffff
    // each header: type, flags, offset, vaddr, paddr, filesz, ...
    val headers = (0 until phnum).map(i => (phoff + i.toLong * phentsize).toInt).map { at =>
      (b.getInt(at), b.getLong(at + 8), b.getLong(at + 16), b.getLong(at + 32))
    }
    val loads = headers.filter(_._1 == PtLoad)
    // an address in memory as its place in the file, by the segment loaded there
    def offset(address: Long): Long = loads.collectFirst {
      case (_, off, vaddr, size) if address >= vaddr && address < vaddr + size => address - vaddr + off
    }.getOrElse(address)
    headers.find(_._1 == PtDynamic).map { case (_, off, _, size) =>
      val entries = (0 until (size / 16).toInt).map(i => (b.getLong((off + i * 16L).toInt), b.getLong((off + i * 16L + 8).toInt)))
        .takeWhile(_._1 != 0L)
      val strtab = entries.collectFirst { case (DtStrtab, v) => offset(v) }.getOrElse(0L)
      def string(at: Long): String = {
        val start = (strtab + at).toInt
        var end = start
        while (b.get(end) != 0) end += 1
        val bytes = new Array[Byte](end - start)
        b.get(start, bytes)
        new String(bytes, "UTF-8")
      }
      def one(tag: Long) = entries.collectFirst { case (t, v) if t == tag => string(v) }
      Dynamic(entries.collect { case (DtNeeded, v) => string(v) }, one(DtSoname), one(DtRpath), one(DtRunpath))
    }
  }
}
