package everyui.app

import everyui.file.{PhotoPlace, PlaceResult}
import everyui.render.Platform

/** Where a photo was taken, blanked in it (`demo=photoplace`): a made-up JPEG of `mb=` megabytes (4) whose EXIF has a GPS
  * directory. Logs `photoplace: removed <bytes> in <ms> ms`, then `photoplace: again none` for the blanked one. */
object PhotoPlaceDemo {
  def run(): Unit = {
    val photo = made(Platform.launchArg("mb").toIntOption.getOrElse(4))
    val from = System.currentTimeMillis()
    val first = PhotoPlace.blank(photo)
    val took = System.currentTimeMillis() - from
    first match {
      case PlaceResult.PlaceRemoved(clean) =>
        Platform.log("photoplace: removed " + clean.length.toString + " in " + took.toString + " ms")
        Platform.log("photoplace: again " + words(PhotoPlace.blank(clean)))
      case other => Platform.log("photoplace: " + words(other))
    }
  }

  private def words(result: PlaceResult): String = result match {
    case PlaceResult.NoPlace => "none"
    case PlaceResult.PlaceRemoved(_) => "removed"
    case PlaceResult.PlaceUnread(why) => "unread, " + why
  }

  // its start, an EXIF segment of one directory whose GPS directory has a latitude's letter, a scan and its end
  private def made(megabytes: Int): Array[Byte] = {
    val head = List(0xff, 0xd8, 0xff, 0xe1, 0, 52, 0x45, 0x78, 0x69, 0x66, 0, 0,
      0x4d, 0x4d, 0, 42, 0, 0, 0, 8,
      0, 1, 0x88, 0x25, 0, 4, 0, 0, 0, 1, 0, 0, 0, 26, 0, 0, 0, 0,
      0, 1, 0, 1, 0, 2, 0, 0, 0, 2, 0x4e, 0, 0, 0, 0, 0, 0, 0,
      0xff, 0xda, 0, 2)
    val all = new Array[Byte](megabytes * 1048576)
    var i = 0
    head.foreach { b =>
      all(i) = b.toByte
      i += 1
    }
    while (i < all.length - 2) {
      all(i) = (i % 251).toByte
      i += 1
    }
    all(all.length - 2) = 0xff.toByte
    all(all.length - 1) = 0xd9.toByte
    all
  }
}
