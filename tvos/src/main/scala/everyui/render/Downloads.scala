package everyui.render

import everyui.tvos.{uiKeptAddress, uiKeptDrop, uiKeptFetch, uiKeptList}

/** Files fetched once and kept on the device (see the Android backend's), on an iPhone and an iPad: each `space` a
  * directory under the app's Application Support, which the system never empties, left out of the person's iCloud backup.
  * A file takes its name only once all of it is there; one is fetched at a time; one on an origin held to a key
  * (`Network.origins`) is asked for by that key alone. An Apple TV keeps no files for an app but ones it may empty at any
  * time, so there none is kept: what would be is streamed each time, and every call answers at once that nothing was. */
object Downloads {
  /** Whether this platform keeps files at all: where it does not, what would be kept is streamed. */
  def available: Boolean = !Platform.tv()

  /** Where `name` in `space` is kept, as an address a player or a picture can be given; "" on an Apple TV. */
  def address(space: String, name: String): String = if (available) uiKeptAddress(space, name) else ""

  /** Fetch `url` into `name` in `space`, then `done` with its address, or with nothing where it could not be had. */
  def fetch(url: String, space: String, name: String, done: Option[String] => Unit): Unit =
    if (available) uiKeptFetch(url, space, name, (kept: String) => done(if (kept.isEmpty) None else Some(kept)))
    else done(None)

  /** What `space` holds: each file's name and size in bytes. */
  def list(space: String, got: List[(String, Long)] => Unit): Unit =
    if (available) uiKeptList(space, (said: List[String]) =>
      got(List.tabulate(said.length / 2)(i => (said(i * 2), said(i * 2 + 1).toLong))))
    else got(Nil)

  /** Everything `space` holds, gone. */
  def drop(space: String, done: () => Unit): Unit = if (available) uiKeptDrop(space, done) else done()
}
