package everyui.render

import android.content.Context
import android.graphics.{Rect, SurfaceTexture}
import android.view.{Surface, TextureView, View}

/** The `TextureView` a video is drawn into in the app's layers ([[ExoMedia]]), keeping what the player draws into for a
  * moment ([[SurfaceStay]]) while the view is out of the window.
  *
  * A `TextureView` gives its texture up as it leaves the window and makes another once it is back, and Media3's
  * `setVideoTextureView` follows it: the decoder is moved off its surface and then onto a new one. A row taken out and
  * put back at once did that to a film just begun, and now and then nothing was drawn from then on. Media3's listener
  * always lets the texture go, so the listener here is this view's own, and the player is given a plain surface.
  *
  * What is kept is let go once the moment has passed, or as the player goes ([[rest]]). Meanwhile the decoder has
  * nobody taking its pictures, as behind a view that is not drawn: it waits, and catches up.
  *
  * `keeps` says whether there is a player to keep it for, `give` hands the player a surface, `take` has it let go of one
  * (waiting until it has), and `back` hears that the view is in the window again with the surface it had. */
private[render] final class VideoTexture(context: Context, keeps: () => Boolean, give: Surface => Unit,
                                         take: Surface => Unit, back: () => Unit)
  extends TextureView(context) with TextureView.SurfaceTextureListener {
  private var texture: Option[SurfaceTexture] = None
  private var surface: Option[Surface] = None
  private val stay = new SurfaceStay

  setSurfaceTextureListener(this)

  /** What the player draws into now. */
  def current: Option[Surface] = surface

  /** A new surface on the texture there is, for a player just made: None until the view has one, which is given then. */
  def fresh(): Option[Surface] = {
    close()
    surface = texture.map(new Surface(_))
    surface
  }

  /** The player is gone or draws elsewhere: its surface let go, and a texture kept for it. */
  def rest(): Unit = {
    close()
    if (stay.returns()) drop()
  }

  /** The time of the picture held, 0 before the first. */
  def stamp: Long = texture.map(_.getTimestamp).getOrElse(0L)

  /** Whether any of it is in sight in the window, so that it takes in what is drawn. */
  def inSight: Boolean =
    isAttachedToWindow && isShown && getWindowVisibility == View.VISIBLE && getGlobalVisibleRect(new Rect)

  private def open(st: SurfaceTexture): Unit = {
    texture = Some(st)
    fresh().foreach(give)
  }

  private def close(): Unit = {
    surface.foreach(_.release())
    surface = None
  }

  private def leave(): Unit = {
    surface.foreach(take)
    close()
  }

  /** The texture let go, unless the view holds it: Android 6 keeps one put back and not drawn since, and would draw it
    * released. */
  private def drop(): Unit = texture.foreach { st =>
    if (getSurfaceTexture ne st) {
      st.release()
      texture = None
    }
  }

  override def onDetachedFromWindow(): Unit = {
    // before the view gives the texture up, which asks whether it is kept (onSurfaceTextureDestroyed)
    val absence = stay.leaves(surface.nonEmpty && keeps())
    if (stay.kept) Platform.after(VideoTexture.Moment, () => if (stay.over(absence)) {
      leave()
      drop()
    })
    super.onDetachedFromWindow()
  }

  override def onAttachedToWindow(): Unit = {
    super.onAttachedToWindow()
    val kept = stay.returns()
    texture.foreach { st =>
      if (kept) {
        if (getSurfaceTexture ne st) setSurfaceTexture(st)
        back()
      }
      // the view's still, its surface let go meanwhile (see drop): the view says nothing of a texture it has
      else if ((getSurfaceTexture eq st) && surface.isEmpty) open(st)
    }
  }

  override def onSurfaceTextureAvailable(st: SurfaceTexture, width: Int, height: Int): Unit = open(st)
  override def onSurfaceTextureSizeChanged(st: SurfaceTexture, width: Int, height: Int): Unit = ()
  override def onSurfaceTextureUpdated(st: SurfaceTexture): Unit = ()

  /** Whether the view is to release the texture itself: not one kept. Android 6 gives it up as the app is stopped too,
    * the view still in the window, and nothing is kept then. */
  override def onSurfaceTextureDestroyed(st: SurfaceTexture): Boolean = !stay.kept && {
    leave()
    texture = None
    true
  }
}

private[render] object VideoTexture {
  /** How long a texture is kept for a view out of the window, in seconds: past any put back in the same pass or the
    * next few, and no longer than `MediaSupport` leaves a player going out of sight. */
  val Moment = 0.5
}
