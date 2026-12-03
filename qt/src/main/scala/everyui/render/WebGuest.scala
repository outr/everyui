package everyui.render

import everyui.component.EmbedSite

/** A web guest running in an embed's node (Nodes.embed): the host's end of its channel.
  *
  * Qt WebEngine is a large library (Chromium) not every app wants, so the guests (`QtWebGuests`, in the optional
  * `qt/web`, which links it) are compiled only into a build that adds them, and found here by name, as the JavaFX
  * desktop finds its own. Without them `Platform.embeds()` is false and an embed shows its fallback. */
trait WebGuest {
  /** The id of the element the guest draws into, which is also its runtime: each embed is a web view of its own. */
  def id: String
  def send(message: String): Unit
  def hear(f: String => Unit): Unit
  def focus(on: Boolean): Unit
  def onFocus(f: Boolean => Unit): Unit
  def release(): Unit
}

/** What makes guests, where the build has it: prepared before the window is made, then a guest for each embed. */
trait WebGuests extends everyui.qt.Instantiable {
  def prepare(): Unit
  def make(node: RenderNode, name: String, site: EmbedSite): WebGuest
  /** A WebView's page in `node`, its bridge named `bridge`. */
  def page(node: RenderNode, bridge: String): WebPage
  /** Whether the engine plays a sound or a video of `contentType`, by its own answers once it has given them (never
    * waited for: before then, by what every Chromium plays). */
  def plays(contentType: String): Boolean
  /** Calls, in a page of the engine's own (`QtCalls`). */
  def calls: CallHost
  /** The engine asked now what it plays, its answers kept for every question after. */
  def preparePlays(): Unit
  /** Whether the engine's own answers are in. */
  def playsKnown(): Boolean
  /** The engine started ahead of the first guest: its guests' profile, then what it plays asked. */
  def warm(): Unit
}

object WebGuest {
  private lazy val maker: Option[WebGuests] = everyui.qt.Os.made[WebGuests]("everyui.render.QtWebGuests")

  /** Whether this build can run a web guest. */
  def available: Boolean = maker.nonEmpty

  /** Before the window: what the web engine must have first (its scheme, shared contexts). */
  def prepare(): Unit = maker.foreach(_.prepare())

  /** A guest running `site` in `node`, if this build can run one. */
  def make(node: RenderNode, name: String, site: EmbedSite): Option[WebGuest] = maker.map(_.make(node, name, site))

  /** A WebView's page in `node`, if this build can show one. */
  def page(node: RenderNode, bridge: String): Option[WebPage] = maker.map(_.page(node, bridge))

  /** Whether this build's engine plays a sound or a video of `contentType` (none without one). */
  def plays(contentType: String): Boolean = maker.exists(_.plays(contentType))
  /** Calls, if this build can carry them. */
  def calls: Option[CallHost] = maker.map(_.calls)

  /** The engine asked now what it plays, where this build has one (`warm` asks it as well). */
  def preparePlays(): Unit = maker.foreach(_.preparePlays())

  /** Whether the engine is started ahead of the first guest (`warm`), as it is unless the app says otherwise before its
    * first window is drawn: an app that wants no engine until its first guest sets it false. */
  var warmUp: Boolean = true

  /** The engine started ahead of the first guest, where this build has one and `warmUp` holds: its guests' profile (the
    * engine's context, Chromium and its GPU: 0.3 s and more of the thread that draws, which the first editor or
    * Terminal paid for inside its embed's turn), then what it plays asked, each on a turn of its own. Half a second
    * after the first window's first paint (`QtDesktop`), never before it, so the window is drawn first. Whether it was. */
  def warm(): Boolean = warmUp && maker.exists { m =>
    m.warm()
    true
  }

  /** Whether the engine's own answers are in. */
  def playsKnown: Boolean = maker.exists(_.playsKnown())
}
