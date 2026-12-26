package everyui.file

import everyui.file.place.{PlaceBytes, PlaceGif, PlaceJpeg, PlaceMedia, PlacePng, PlaceTiff, PlaceTrailer, PlaceWebp}

/** Where a photo or a video was taken, blanked in the file itself: the same length, nothing encoded again, the picture,
  * its date and which way up it is as they were. What a file is, is told from its bytes, never from its name.
  *
  * Read: JPEG, PNG, WebP, HEIC/HEIF/AVIF, GIF, BMP (which has nowhere to say it), TIFF and DNG, and MP4/MOV. The place is
  * looked for where these formats have one: EXIF's GPS directory, XMP's and IPTC's fields for coordinates and for a
  * place's names, and a video's location keys. Anything else, and any file cut short or put together wrongly, is
  * `PlaceUnread`. Not looked at: what somebody wrote in words (a caption, keywords, a comment), a camera maker's own notes
  * in the EXIF, and the picture. (0.1.123) */
object PhotoPlace {
  /** `bytes` without the place. They are not written to: what is blanked is a copy. */
  def blank(bytes: Array[Byte]): PlaceResult = {
    val b = new PlaceBytes(bytes.slice(0, bytes.length))
    try read(b)
    catch { case _: Throwable => b.fail("the file could not be read") }
    if (b.unread) PlaceResult.PlaceUnread(b.why)
    else if (b.found) PlaceResult.PlaceRemoved(b.data)
    else PlaceResult.NoPlace
  }

  private def read(b: PlaceBytes): Unit =
    if (b.total < 12) b.fail("too short to be a picture or a video")
    else if (b.at(0) == 0xff && b.at(1) == 0xd8) PlaceTrailer.blank(b, PlaceJpeg.blank(b, 0), b.total, false, 0)
    else if (b.at(0) == 0x89 && b.has(1, "PNG\r\n") && b.at(6) == 0x1a && b.at(7) == 0x0a) PlacePng.blank(b)
    else if (b.has(0, "RIFF") && b.has(8, "WEBP")) PlaceWebp.blank(b)
    else if (b.has(0, "GIF87a") || b.has(0, "GIF89a")) PlaceGif.blank(b)
    else if (b.has(0, "BM")) bitmap(b)
    else if (b.has(0, "II") || b.has(0, "MM")) PlaceTiff.file(b)
    else if (PlaceMedia.begins(b)) PlaceMedia.blank(b, 0, b.total, false, 0)
    else b.fail("not a type whose place can be read")

  // a BMP: two words kept zero, where its pixels are, and a header of one of the sizes there are
  private def bitmap(b: PlaceBytes): Unit = {
    val pixels = b.int(10, true)
    val header = b.int(14, true)
    if (b.int(6, true) != 0 || pixels < 0 || pixels > b.total || !List(12, 40, 52, 56, 64, 108, 124).contains(header))
      b.fail("not a BMP that can be read")
  }
}
