package everyui.file.place

/** The place in Photoshop's image resources, which is where a JPEG keeps its IPTC: blocks one after another, each
  * "8BIM", its number, a name, its length and its bytes, the name and the bytes each made an even length. */
private[everyui] object PlacePhotoshop {
  private val signatures: List[String] = List("8BIM", "MeSa", "AgHg", "PHUT", "DCSR")

  /** The resources that are all of `b`. */
  def blank(b: PlaceBytes): Unit = {
    var i = 0
    while (i < b.total && !b.unread) {
      if (b.at(i) == 0 && b.zeros(i, b.total)) i = b.total
      else if (!signed(b, i)) b.fail("Photoshop resources that cannot be read")
      else {
        val number = b.short(i + 4, false)
        val name = b.at(i + 6) + 1
        val sized = i + 6 + name + name % 2
        val length = b.int(sized, false)
        val from = sized + 4
        if (!b.fits(from, length, b.total)) b.fail("a Photoshop resource cut short")
        else {
          val held = List((from, length))
          if (length > 0) {
            if (number == 0x0404) b.part(held)(p => PlaceIptc.blank(p))
            else if (number == 0x0424) b.part(held)(p => PlaceXmp.blank(p))
            else if (number == 0x0422 || number == 0x0423) b.part(held)(p => PlaceTiff.blank(p, 0))
          }
          i = from + length
          // (some leave out the byte that makes it even)
          if (length % 2 == 1 && !signed(b, i)) i += 1
        }
      }
    }
  }

  private def signed(b: PlaceBytes, i: Int): Boolean = signatures.exists(s => b.has(i, s))
}
