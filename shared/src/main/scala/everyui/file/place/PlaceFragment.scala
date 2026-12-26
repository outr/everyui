package everyui.file.place

/** A piece of a JPEG's extended XMP, which is cut up over as many segments as it needs: whose it is (`owner`, the same 32
  * letters on each), how long the whole is, where in it this piece goes, and where in the file it is. */
private[everyui] case class PlaceFragment(owner: String, whole: Int, offset: Int, from: Int, length: Int)
