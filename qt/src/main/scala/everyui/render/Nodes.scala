package everyui.render

import everyui.qt.{Abi, Host, Ids}

/** Backend node factories. */
object Nodes {
  def richEditor(): RenderNode = container()
  def form(kind: String): RenderNode = container()
  /** A page of the web: a box holding Qt WebEngine's view of it (`WebPage`) where the build has everyui-qt-web, else
    * an empty box. */
  def web(bridge: String): RenderNode = {
    val node = container()
    node.webPage = WebGuest.page(node, bridge)
    node
  }
  /** An embed's box (everyui.component.Embed): a box, holding for a `site` a web view that runs it (WebGuest) where
    * the build has one, the keys the guest's while the focus is in it (`Platform.keyEmbed`). */
  def embed(name: String, site: everyui.component.EmbedSite): RenderNode = {
    val node = container()
    Platform.embedNames(node.sg) = name
    if (site != null) node.guest = WebGuest.make(node, name, site)
    node
  }

  /** A window's content, its root, as `everyui.Window` makes it for the window acting (`QtWindow.current`): the first
    * root the layer's first window's (made by eui_init), each after it a window of its own (eui_window_open), not shown
    * until the launcher shows it. */
  def root(): RenderNode = {
    val node = make(Ids.Box)
    val w = everyui.qt.QtWindow.current
    if (!firstRooted) {
      firstRooted = true
      Abi.eui_set_root(node.sg)
    }
    else Abi.eui_window_open(node.sg, w.width.toInt, w.height.toInt)
    everyui.qt.QtWindow.rooted(w, node.sg)
    node
  }
  private var firstRooted = false
  /** A paragraph of styled runs (`everyui.component.RichText`): words that draw them. */
  def richText(): RenderNode = text()
  /** Words, in the desktop's default ink and face until the app sets its own. */
  def text(): RenderNode = {
    val node = make(Ids.Text)
    node.setColor("#1c1b1f")
    node
  }
  def container(): RenderNode = make(Ids.Box)
  /** A drawing (everyui.draw.Drawing): a box that draws its figures. */
  def drawing(): RenderNode = container()
  /** A field (a QLineEdit), its words hidden for a secret, with no box of its own. */
  def input(secure: Boolean): RenderNode = {
    val node = make(if (secure) Ids.Secret else Ids.Field)
    node.setColor("#1c1b1f")
    node
  }
  /** A box of lines to type in (a QPlainTextEdit), wrapping, with no box of its own. */
  def textArea(): RenderNode = {
    val node = make(Ids.Area)
    node.setColor("#1c1b1f")
    node.setWhiteSpace("pre-wrap")
    node
  }
  def link(): RenderNode = container()
  /** A drop-down draws itself here: its node is a line of text. */
  def select(): RenderNode = text()

  /** A Material Icons glyph, by codepoint, `size` pixels. */
  def icon(glyph: String, size: Double): RenderNode = {
    val node = text()
    node.setFont("Material Icons", 400, size)
    node.setText(glyph)
    node
  }
  /** A video or a sound: a player where the build has everyui-qt-media's (`QtMedia`), else a box. */
  def video(): RenderNode = {
    QtMedia.prepare()
    make(Ids.Video)
  }
  def audio(): RenderNode = {
    QtMedia.prepare()
    make(Ids.Audio)
  }

  /** A picture stretched to its box. */
  def image(uri: String, width: Double, height: Double): RenderNode = {
    val node = make(Ids.Image)
    node.setWidth(width)
    node.setHeight(height)
    node.setImageSource(uri)
    node
  }

  private def make(kind: Int): RenderNode = new RenderNode(Abi.eui_node_new(kind), kind)
}
