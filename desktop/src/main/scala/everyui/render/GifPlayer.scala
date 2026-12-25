package everyui.render

import java.util.concurrent.{ExecutorService, Executors}
import javafx.scene.image.{ImageView, WritableImage}

/** A GIF played in one view, from its first frame there already (`still`): each next frame worked out off the FX thread,
  * then drawn there once the one before has shown for its time, one held at a time. Stopped (`play(false)`) nothing is
  * worked out and nothing is waited for, and it goes on from the frame it is at. It plays as many times as its file
  * says and stays at its last frame. On the FX thread. */
private[render] final class GifPlayer(view: ImageView, still: MovingStill) {
  private val file = still.file
  // its own copy of the picture, made as it first moves
  private var canvas: GifCanvas = null
  private var picture: WritableImage = null
  private var buffer: javafx.scene.image.PixelBuffer[java.nio.IntBuffer] = null
  private var going = false
  private var at = 0
  private var runs = 0
  // when the next frame is due (Platform.ticks), and which start of it is waited for: one stopped since is not heard
  private var due = 0.0
  private var turn = 0
  private var drawn = 0

  /** The frame it is at, and how many it has drawn since it was made: a spec's. */
  def frame: Int = at
  def shown: Int = drawn

  def play(on: Boolean): Unit = if (on != going) {
    going = on
    turn += 1
    if (on) {
      due = Platform.ticks() + file.frames(at).delay
      next()
    }
  }

  // the frame after this one got ready and drawn when it is due; none after the last of the last run
  private def next(): Unit = {
    val to = (at + 1) % file.frames.size
    if (to != 0 || file.runs == 0 || runs + 1 < file.runs) {
      val mine = turn
      GifPlayer.workers.execute(() => {
        val colours = file.pixels(file.frames(to))
        javafx.application.Platform.runLater(() => if (mine == turn) {
          val left = due - Platform.ticks()
          if (left <= 1.0) draw(to, colours)
          else Timers.after(left / 1000.0, () => if (mine == turn) draw(to, colours))
        })
      })
    }
  }

  private def draw(to: Int, colours: Array[Int]): Unit = {
    if (canvas == null) {
      canvas = new GifCanvas(file, still.pixels.clone())
      buffer = MovingStill.buffer(file, canvas.pixels)
      picture = new WritableImage(buffer)
    }
    if (to == 0) runs += 1
    buffer.updateBuffer { _ =>
      canvas.draw(to, colours)
      null
    }
    if (!(view.getImage eq picture)) view.setImage(picture)
    at = to
    drawn += 1
    // timed from when it was due, so it keeps its pace, but never hurried to catch up with what it missed
    due = math.max(due, Platform.ticks() - file.frames(at).delay) + file.frames(at).delay
    next()
  }
}

private[render] object GifPlayer {
  // two, so a large picture does not hold up a page of small ones
  private lazy val workers: ExecutorService = Executors.newFixedThreadPool(2, r => {
    val thread = new Thread(r, "everyui-gif")
    thread.setDaemon(true)
    thread
  })
}
