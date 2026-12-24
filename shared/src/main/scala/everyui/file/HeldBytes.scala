package everyui.file

/** Pictures held as bytes in the app's memory (`Files.source` with `inMemory`), each by a short address of its own
  * (`everyui-bytes:<n>`) that Android and the desktop's backends draw it from, until it is released. Read on the threads
  * that decode pictures too. Kept apart from Files, which a Roku and an Apple TV compile, as those hold a picture their
  * own way. */
private[everyui] object HeldBytes {
  /** The start of each address. */
  val scheme: String = "everyui-bytes:"

  @volatile private var held: Map[String, (String, Array[Byte])] = Map.empty
  private var made = 0

  /** `bytes`, a picture of type `mime`, held as they are (not copied): their address, or "" for anything not a
    * picture, which nothing here shows from memory. */
  def keep(bytes: Array[Byte], mime: String): String =
    if (!mime.trim.toLowerCase.startsWith("image/")) ""
    else synchronized {
      made += 1
      val address = scheme + made.toString
      held = held + (address -> (mime, bytes))
      address
    }

  /** Whether `address` is one of these, held still or not. */
  def is(address: String): Boolean = address.startsWith(scheme)

  /** The type and the bytes held at `address`; None once released, or for any other address. */
  def apply(address: String): Option[(String, Array[Byte])] = held.get(address)

  /** The bytes at `address` let go: whether they were held. */
  def release(address: String): Boolean = synchronized {
    val had = held.contains(address)
    held = held - address
    had
  }
}
