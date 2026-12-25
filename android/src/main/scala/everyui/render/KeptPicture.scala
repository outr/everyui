package everyui.render

/** A picture `PictureStore` has: the name it is kept under, when it was fetched (milliseconds), and its encoded bytes. */
private[render] case class KeptPicture(name: String, fetched: Long, bytes: Array[Byte])
