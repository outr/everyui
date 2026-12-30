package everyui.component

import reactify.Var
import everyui.component.types.Prop
import everyui.file.Files
import everyui.image.{Image, ImageBudget, PictureLoad}
import everyui.network.PinnedOrigins
import everyui.render.{Nodes, Platform, RenderNode}

class ImageView(node: RenderNode = Nodes.image("", 0.0, 0.0)) extends Component(node) {
  lazy val image: Var[Image] = {
    val v = Var[Image](Image.empty)
    v.attach { i =>
      // the source made for it from bytes let go, as another picture takes its place
      if (made.nonEmpty && i.source != made) {
        Files.release(made)
        made = ""
      }
      // a picture kept out of sight is another's now: let go, and this one drawn as the view comes back
      if (holding()) draw(i.source) else letGo()
      if (sizedByPicture()) {
        size.width @= i.width
        size.height @= i.height
      }
    }
    own(v)
  }

  /** Whether it takes its picture's own size as the picture is set: on by default. Off for a view the app sizes itself
    * (an avatar, a picture fitted to a box), which keeps its size whatever comes, and never, as a picture that came in
    * the middle of another change once was, drawn at the picture's own size after the app had set its own. */
  lazy val sizedByPicture: Var[Boolean] = own(Var(true))

  /** Whether the picture is in sight. A view out of sight keeps its picture while those so kept fit in
    * `ImageBudget.megabytes`, and else lets it go (a rail scrolled far past keeps a poster apiece otherwise, which on
    * a television is most of the memory the app takes, and a tab not shown its every picture), taking it up again as it
    * comes back: what it shows is remembered either way. One let go takes it up again by itself as it comes on the
    * screen (`isActive`), whatever brought it there, unless it is out of a scroll's view: a row a list put away as its
    * screen was left and put back after the screen came back was walked by nothing (`showing` passes over what is
    * hidden), and drew nothing for as long as it lived. One that failed as it was taken up is asked for again the next
    * time it comes on the screen. */
  private[everyui] lazy val holding: Var[Boolean] = {
    val v = Var(true)
    v.attach { on =>
      if (on) {
        unwatchBack()
        unkeep()
        draw(image().source)
      }
      else {
        // (kept is drawn as it was: nothing to do)
        outKept = !ended && ImageBudget.aside(this, drawnBytes, Platform.ticks() - drawnSince)
        if (!outKept) draw("")
        if (!ended) watchBack()
      }
      tellPlaying()
    }
    v
  }

  // while it is let go, or its picture failed as it was drawn again, what hears it come on the screen again
  private var backWatch: reactify.reaction.Reaction[Boolean] = null
  private def watchBack(): Unit = if (backWatch == null) {
    backWatch = isActive.attach { on =>
      if (on && !ended) {
        if (holding()) {
          if (failed) draw(image().source)
        }
        else if (!ImageView.scrolledAway(this)) holding @= true
      }
    }
  }
  private def unwatchBack(): Unit = if (backWatch != null) {
    isActive.reactions -= backWatch
    backWatch = null
  }

  // the source the node draws, the bytes it is counted at (`ImageBudget`) and since when, whether it is kept out of
  // sight, and whether the view is being taken apart
  private[everyui] var drawnSource = ""
  private[everyui] var drawnBytes: Double = 0.0
  private var drawnSince = 0.0
  private var outKept = false
  private var ended = false

  /** `source` drawn (or nothing, for ""), counted as its picture's bytes. */
  private def draw(source: String): Unit = {
    if (source.nonEmpty) drawnSince = Platform.ticks()
    if (source != drawnSource || source.isEmpty || failed) {
      if (!ended && (drawnSource.nonEmpty || (drawingNow != null && source.nonEmpty))) listen()
      // the one that failed, asked for again: a node given the address it has may do nothing
      if (failed && !olderDrawn && source.nonEmpty && source == drawnSource) node.setImageSource("")
      failed = false
      olderDrawn = false
      coming = false
      drawnSource = source
      // (before its picture is asked for, so one that is not to move never does first)
      if (!watchesPlaying && !ended && ImageView.mayMove(source)) watchPlaying()
      // (it can come, or fail, before this returns)
      // (one on an origin held to a key is drawn only where the platform can hold it to one)
      node.setImageSource(if (PinnedOrigins.app.unpinnable(source)) "" else source)
      coming = listening && source.nonEmpty && node.imageComing()
    }
    val bytes = if (source.isEmpty) 0.0 else ImageBudget.bytesOf(image())
    if (bytes != drawnBytes) {
      ImageBudget.counted(drawnBytes, bytes)
      drawnBytes = bytes
      if (bytes > 0.0) ImageBudget.sized(this, image())
    }
    if (drawingNow != null) drawingNow @= isDrawn
  }

  // what the node says of the picture it was given last: heard once a second is asked for or it is let go (the first is
  // usually given it loaded) and wherever `drawing` is followed. That it failed, whether the one before it is still
  // drawn, and that it is on its way with nothing drawn meanwhile
  private var listening = false
  private var failed = false
  private var olderDrawn = false
  private var coming = false
  private def listen(): Unit = if (!listening) {
    listening = true
    node.hearImage((drawn, older) => told(drawn, older))
  }
  private def told(drawn: Boolean, older: Boolean): Unit = if (!ended && drawnSource.nonEmpty) {
    coming = false
    failed = !drawn
    olderDrawn = older
    // one that failed is asked for again as it next comes on the screen
    if (failed) watchBack() else if (holding()) unwatchBack()
    if (drawingNow != null) drawingNow @= isDrawn
  }
  private def isDrawn: Boolean = drawnSource.nonEmpty && !coming && (!failed || olderDrawn)

  /** Whether it draws a picture now: one is set, it holds it (`holding`, kept out of sight or in sight), not let go,
    * and it has come. False while one let go is on its way again, and where it then failed, unless the picture before
    * it is still drawn; one that failed is asked for again as the view next comes on the screen. What an avatar follows
    * to show their letter wherever its picture is not drawn. Made the first time it is asked. */
  def drawing: reactify.Val[Boolean] = {
    if (drawingNow == null) {
      if (drawnSource.nonEmpty && !ended) {
        listen()
        if (!failed) coming = node.imageComing()
      }
      drawingNow = own(Var(isDrawn))
    }
    drawingNow
  }
  private var drawingNow: Var[Boolean] = null

  /** Whether its picture moves, where it is one that does (an animated GIF or WebP: `moves`): on as it is made, but off
    * where people ask for less motion (`everyui.motion.ReduceMotion`, followed until this is set). Off, it shows the
    * frame it stopped at, or the first where it never moved, and on goes on from there; a browser that cannot stop a
    * picture itself shows the first (CONSUMING.md). Out of sight, or with the app away, it is at rest either way. A
    * still picture is drawn alike whatever this says.
    * {{{
    *   gif.onClick(gif.playing @= !gif.playing())
    * }}} */
  lazy val playing: Var[Boolean] = {
    val v = own(Var(!everyui.motion.ReduceMotion()))
    v.attach(_ => tellPlaying())
    v
  }

  /** Whether the picture drawn has more than one frame that this platform plays, for a "GIF" badge or a play button:
    * false until that is known, and always where none is played (a Roku). Found out from the first time it is asked, as
    * a browser may have to read the picture's file for it. */
  def moves: reactify.Val[Boolean] = {
    if (movesNow == null) {
      movesNow = own(Var(false))
      if (!ended) node.hearImageMoves(on => if (!ended) movesNow @= on)
    }
    movesNow
  }
  private var movesNow: Var[Boolean] = null

  // whether what says if its picture plays is followed (from the first that may move: `ImageView.mayMove`), and what the
  // node was told last. In a browser, which plays every picture it is given and rests those out of sight itself, only
  // `playing` is followed, and the node told nothing while that is on
  private var watchesPlaying = false
  private var toldPlaying = everyui.PlatformKinds.browser(Platform.kind)
  private def watchPlaying(): Unit = {
    watchesPlaying = true
    // (no value being worked out as the picture is set is to follow these)
    reactify.Val.untracked {
      if (!everyui.PlatformKinds.browser(Platform.kind)) isActive.attach(_ => tellPlaying())
      tellPlaying()
    }
  }
  private def tellPlaying(): Unit = if (watchesPlaying && !ended) {
    val on = reactify.Val.untracked(playing.get &&
      (everyui.PlatformKinds.browser(Platform.kind) || (holding.get && isActive.get)))
    if (on != toldPlaying) {
      toldPlaying = on
      node.setImagePlaying(on)
    }
  }

  private def unkeep(): Unit = if (outKept) {
    outKept = false
    ImageBudget.back(this, drawnBytes)
  }

  /** Its picture let go: out of sight past `ImageBudget`, or another picture set while it is out of sight. */
  private[everyui] def letGo(): Unit = {
    unkeep()
    if (drawnSource.nonEmpty || drawnBytes > 0.0) draw("")
  }

  /** What the picture shows, in words, for whatever cannot see it: a screen reader, a search engine. Empty says it is
    * only decoration. */
  lazy val alt: Prop[String] = own(new Prop[String]("", a => node.setAlt(a)))

  /** The picture in one colour, its transparency kept: a white sprite in the theme's accent, say. None draws it as it
    * is. */
  lazy val tint: Prop[Option[everyui.Color]] =
    own(new Prop[Option[everyui.Color]](None, t => node.setTint(t.map(c => c.toHex).getOrElse(""))))

  /** Whether a picture drawn larger than it is, is smoothed: on, as a photo should be. Off, each of its pixels is a sharp
    * square, for looking at them one by one or for pixel art. One drawn in a box smaller than itself is smoothed either
    * way. The box is what counts, not what the view is in: inside a `ZoomCanvas` that scales it, turn it off only once
    * the canvas is past the picture's own size. A Roku and the JavaFX desktop smooth always.
    * {{{
    *   picture.smooth := canvas.view().scale < 2.0
    * }}} */
  lazy val smooth: Var[Boolean] = {
    val v = own(Var(true))
    val drawn = own(Var(true))
    drawn.attach(on => node.setImageSmooth(on))
    drawn := v() || size.width() < image().width || size.height() < image().height
    v
  }

  /** The picture at `source` (a site-absolute path, a relative path to the app's own file, an address with a scheme,
    * as `Image(source)` takes) shown once it has loaded, and asked for again by itself where it fails (`PictureLoad`:
    * after a wait that grows, as the network comes back, as the app comes back to the front), never once it has
    * loaded. Another address puts away what it showed and starts afresh; "" shows nothing. `pictureLoaded` and
    * `pictureFailed` say how it stands. */
  def load(source: String): Unit = {
    // (put away before asking: a file's picture can come at once)
    if (source != pictures.source && image().source.nonEmpty) image @= Image.empty
    pictures.load(source)
  }

  /** Whether the picture `load` asked for last has loaded and is shown. */
  lazy val pictureLoaded: reactify.Val[Boolean] = pictures.loaded

  /** Whether the latest try at the picture `load` asked for last failed, so none of it is shown: it is asked for again
    * by itself. */
  lazy val pictureFailed: reactify.Val[Boolean] = pictures.failed

  // what `load` asks with, made the first time it is wanted
  private var loads: PictureLoad = null
  private def pictures: PictureLoad = {
    if (loads == null) loads = new PictureLoad(this, loaded => image @= loaded)
    loads
  }

  // the source made for it from bytes (`showBytes`), and one still loading
  private var made = ""
  private var waiting = ""

  /** `bytes`, a picture of type `mime`, shown once it has loaded, from a source made for this view alone
    * (`Files.source`: an object URL on the web, a file elsewhere): it is let go (`Files.release`) as another picture
    * takes its place or the view is disposed of, so the app has none to release. Nothing shows where the platform
    * shows nothing from bytes (a Roku, tvOS). With `inMemory` no file is written, and those show it too (0.1.109). */
  def showBytes(bytes: Array[Byte], mime: String, inMemory: Boolean = false): Unit = {
    if (loads != null) loads.load("")
    letWaitingGo()
    val source = Files.source(bytes, mime, inMemory)
    if (source.nonEmpty) {
      waiting = source
      Platform.loadImage(source, (w, h) => if (waiting == source) {
        waiting = ""
        image @= new Image(source, w, h)
        made = source
      })
    }
  }

  private def letWaitingGo(): Unit = if (waiting.nonEmpty) {
    Files.release(waiting)
    waiting = ""
  }

  /** Its picture let go too, in case something that lives on still holds the view, and the source made for it. */
  override def dispose(): Unit = {
    ended = true
    unwatchBack()
    if (listening) node.unhearImage()
    letGo()
    holding @= false
    letWaitingGo()
    if (made.nonEmpty) {
      Files.release(made)
      made = ""
    }
    super.dispose()
  }

  override def kind: String = "ImageView"
}

object ImageView {
  /** Whether the picture at `source` may move here, going by its address: not on a Roku, which plays none, nor one named
    * or typed as a kind that never does (.jpg, .jpeg, .bmp, .ico, .svg; a `data:` address by its type), so a rail of
    * posters follows nothing for it. Any other may, whatever its name. */
  private[everyui] def mayMove(source: String): Boolean =
    if (source.isEmpty || Platform.kind == everyui.PlatformKind.Roku) false
    else if (source.startsWith("data:")) {
      val typed = source.takeWhile(c => c != ';' && c != ',').toLowerCase
      typed != "data:image/jpeg" && typed != "data:image/svg+xml" && typed != "data:image/bmp"
    }
    else {
      val named = source.takeWhile(c => c != '?' && c != '#').toLowerCase
      !named.endsWith(".jpg") && !named.endsWith(".jpeg") && !named.endsWith(".svg") && !named.endsWith(".bmp") &&
        !named.endsWith(".ico")
    }

  /** Whether what is under `c` (and `c` itself) draws its pictures: off while it is out of sight, so a rail scrolled
    * away keeps no poster and a tab not shown no picture, and on again as it comes back, but for a card still out of
    * its rail's view, or hidden in it, which its rail turns on as it comes into it or is shown
    * (`ScrollContainer`). What drops a picture is the platform's: the page's `img` its `src`, JavaFX's and Android's view
    * their bitmap (held on only by the platform's
    * cache of pictures, which lets the longest unwanted go), a Roku's Poster and tvOS's view their texture, each once
    * those kept out of sight are past `ImageBudget`. With `passHidden`, what is hidden under `c` (`visible` false: a
    * tab kept but not shown) is passed over, left as it was. Walked with a list rather than by recursion (a Roku's
    * stack is small). */
  def showing(c: Component, on: Boolean, passHidden: Boolean = false): Unit = {
    var pending: List[Component] = List(c)
    while (pending.nonEmpty) {
      val at = pending.head
      pending = pending.tail
      val scrolledAway = on && !(at eq c) && at.parent().flatMap(_.parent()).exists {
        case s: ScrollContainer => s.culls(at) && (!at.notHidden || s.outOfView(at))
        case _ => false
      }
      if (!scrolledAway && !(passHidden && !(at eq c) && !at.notHidden)) {
        pending = at.childComponents.toList ::: pending
        at match {
          case i: ImageView => i.holding @= on
          case _ => ()
        }
      }
    }
  }

  /** Whether `view`, or something it is in, is out of a scroll's view now (a `ScrollContainer`'s child, a
    * `LazyColumn`'s row, hidden from the page on the web): what does not take its picture up as it comes on the screen,
    * the scroll taking it up as it comes into view. */
  private[everyui] def scrolledAway(view: Component): Boolean = {
    var at: Option[Component] = Some(view)
    var away = false
    while (!away && at.nonEmpty) {
      val c = at.get
      away = c.parent() match {
        case Some(l: everyui.list.LazyColumn) => l.outOfView(c)
        case Some(m: everyui.list.VirtualMasonry[?]) => m.outOfView(c)
        case Some(p) => p.parent() match {
          case Some(s: ScrollContainer) => s.outOfView(c)
          case _ => false
        }
        case None => false
      }
      at = c.parent()
    }
    away
  }

  /** The image at `source` (a site-absolute path or a URL), scaled to `height` pixels tall at its own proportions once
    * it has loaded: a logo, say. One that fails is asked for again by itself (`load`). */
  def apply(source: String, height: Double): ImageView = {
    val view = new ImageView
    view.sizedByPicture @= false
    // sized as each try settles: no width while it has not loaded
    def fit(): Unit = {
      val loaded = view.image()
      view.size.width @= (if (loaded.height > 0.0) loaded.width * height / loaded.height else 0.0)
      view.size.height @= height
    }
    view.pictureLoaded.attach(on => if (on) fit())
    view.pictureFailed.attach(on => if (on) fit())
    view.load(source)
    view
  }
}
