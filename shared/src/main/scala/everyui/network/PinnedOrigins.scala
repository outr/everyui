package everyui.network

/** The origins the app holds to a key (`Network.origins`), as every transport asks after them. It is in the shared layer
  * because pictures and videos, which do not know the network module, keep to it too; the network module compiles it
  * without the rest of that layer. */
class PinnedOrigins {
  // each by its address, one way (`OriginAddress`). Read on the transports' threads
  @volatile private var list: List[(String, PinnedOrigin)] = Nil

  /** Whether this platform can hold a server to a key: said by the network module (`Network.origins`). Where it is not,
    * what is asked of a pinned origin is refused. */
  @volatile var held: Boolean = false

  /** Whether its player can too, where the platform can at all (`held`): said by the backend whose player cannot, as an
    * Apple device's in an app built without VLCKit. There a call, a socket and a picture of a pinned origin are had, and
    * a video, its captions and its thumbnails refused (`Network.pinsVideo`). */
  @volatile var heldMedia: Boolean = true

  /** `origins` in place of those there were, from the next request on. One that is not `https://host[:port]`, is there
    * twice, or is strict and at no IP address, is an IllegalArgumentException, and those there were stay. */
  def @=(origins: List[PinnedOrigin]): Unit = {
    var next: List[(String, PinnedOrigin)] = Nil
    origins.foreach { o =>
      OriginAddress.problem(o.origin).foreach(why => throw new IllegalArgumentException("A pinned origin's address: " + why))
      val address = OriginAddress.of(o.origin).getOrElse("")
      if (next.exists(n => n._1 == address))
        throw new IllegalArgumentException("A pinned origin is there twice: " + address)
      if (o.strict && OriginAddress.literal(address).isEmpty)
        throw new IllegalArgumentException("A strict pinned origin must be at an IP address: " + address)
      next = next :+ ((address, o))
    }
    list = next
  }

  /** The origins now. */
  def apply(): List[PinnedOrigin] = list.map(e => e._2)

  /** The same with the address of each, the very same list until they are set again. */
  def entries: List[(String, PinnedOrigin)] = list

  def isEmpty: Boolean = list.isEmpty

  /** The address of the pinned origin `url` is on, None where it is on none. */
  def address(url: String): Option[String] =
    if (list.isEmpty) None else OriginAddress.of(url).filter(a => list.exists(e => e._1 == a))

  /** Whether `url`, of a call, a socket or a picture, is on a pinned origin that this platform cannot hold to its key, and
    * so is not to be asked for. */
  def unpinnable(url: String): Boolean = !held && address(url).nonEmpty

  /** The same of a video, its captions and its thumbnails, which the platform's player must be able to hold to a key as
    * well (`heldMedia`). */
  def refuses(url: String): Boolean = !(held && heldMedia) && address(url).nonEmpty

  /** Whether a request for `url` may carry what goes with the video at `film`: not to another origin than a pinned
    * film's, nor to one not pinned while no film says whose the headers are. Always where nothing is pinned. */
  def mayCarry(film: String, url: String): Boolean =
    if (list.isEmpty) true
    else if (film.isEmpty) address(url).nonEmpty
    else address(film).forall(home => OriginAddress.of(url).exists(a => a == home))
}

object PinnedOrigins {
  /** The app's own. */
  val app: PinnedOrigins = new PinnedOrigins
}
