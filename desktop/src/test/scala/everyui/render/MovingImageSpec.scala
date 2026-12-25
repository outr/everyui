package everyui.render

import everyui.component.{Container, ImageView}
import everyui.file.Files
import everyui.image.{Image, TestGif}
import everyui.motion.ReduceMotion
import everyui.{FxSpec, ui}

/** A picture that moves in an `ImageView` (`playing`, `moves`): played while it is on the screen and is to play, from the
  * frame it stopped at, as often as its file says, and nothing done for it otherwise. That one does not move is seen
  * beside another that does: while that draws several frames more, the first has drawn none. */
class MovingImageSpec extends FxSpec {
  private var beside: ImageView = null

  private def gif(shown: Seq[Int], again: Option[Int] = Some(0)): Array[Byte] = TestGif.plain(8, shown, again = again)

  private def player(v: ImageView): GifPlayer = v.node.player
  private def shown(v: ImageView): Int = fx(if (player(v) == null) 0 else player(v).shown)

  /** The colour drawn at a place in the picture. */
  private def colour(v: ImageView): Int = v.node.fx match {
    case i: javafx.scene.image.ImageView => i.getImage.getPixelReader.getArgb(3, 3) & 0xffffff
    case _ => -1
  }

  /** A view of `bytes` on the screen, its picture there. */
  private def view(bytes: Array[Byte]): ImageView = {
    val v = fx {
      val v = new ImageView
      ui.children += v
      v.showBytes(bytes, "image/gif", inMemory = true)
      v
    }
    eventually(v.image().source.nonEmpty) shouldBe true
    v
  }

  /** `v` draws no frame while the one beside it draws six more. */
  private def still(v: ImageView): Unit = {
    // (a frame already on its way to the thread that draws is not heard once stopped)
    val was = shown(v)
    val from = shown(beside)
    eventually(player(beside).shown >= from + 6) shouldBe true
    shown(v) shouldBe was
  }

  override def beforeAll(): Unit = {
    super.beforeAll()
    onStage()
    fx(ui.children.clear())
    beside = view(gif(Seq(0, 1)))
  }

  override def afterAll(): Unit = {
    fx {
      ReduceMotion.on @= false
      ui.children.clear()
      beside.dispose()
    }
    offStage()
    super.afterAll()
  }

  private def gone(v: ImageView): Unit = fx {
    ui.children -= v
    v.dispose()
  }

  "A picture that moves" should {
    "play, stop at the frame it is at, and go on from it" in {
      val v = view(gif(Seq(0, 1, 2)))
      fx(v.moves()) shouldBe true
      eventually(player(v).shown >= 4) shouldBe true
      fx(colour(v) shouldBe TestGif.colours(player(v).frame))
      val at = fx {
        v.playing @= false
        player(v).frame
      }
      still(v)
      fx(player(v).frame) shouldBe at
      fx(colour(v)) shouldBe TestGif.colours(at)
      fx(v.moves()) shouldBe true
      val drew = shown(v)
      fx(v.playing @= true)
      eventually(player(v).shown > drew) shouldBe true
      fx(player(v).frame shouldBe (at + player(v).shown - drew) % 3)
      gone(v)
    }

    "rest while it is out of sight, and go on as it is back" in {
      val v = view(gif(Seq(0, 1, 2)))
      eventually(player(v).shown >= 1) shouldBe true
      fx(v.visible @= false)
      still(v)
      val drew = shown(v)
      fx(v.visible @= true)
      eventually(player(v).shown > drew) shouldBe true
      gone(v)
    }

    "play as many times as its file says and stay at its last frame" in {
      val once = view(gif(Seq(0, 1, 2), again = None))
      val twice = view(gif(Seq(0, 1), again = Some(1)))
      eventually(player(once).shown == 2 && player(twice).shown == 3) shouldBe true
      still(once)
      still(twice)
      fx(colour(once)) shouldBe TestGif.colours(2)
      fx(colour(twice)) shouldBe TestGif.colours(1)
      gone(once)
      gone(twice)
    }

    "show its first frame and never move where less motion is asked for, until the app says so" in {
      fx(ReduceMotion.on @= true)
      try {
        val v = view(gif(Seq(2, 1)))
        fx(v.playing()) shouldBe false
        fx(v.moves()) shouldBe true
        // (the one beside it follows it too, until it is told to play)
        fx(beside.playing @= true)
        still(v)
        shown(v) shouldBe 0
        fx(colour(v)) shouldBe TestGif.colours(2)
        fx(v.playing @= true)
        eventually(player(v).shown >= 2) shouldBe true
        gone(v)
      } finally fx(ReduceMotion.on @= false)
    }

    "be let go as another picture takes its place, or none, and with its view" in {
      val v = view(gif(Seq(0, 1)))
      fx(v.moves()) shouldBe true
      fx(v.showBytes(gif(Seq(3)), "image/gif", inMemory = true))
      eventually(player(v) == null) shouldBe true
      fx(v.moves()) shouldBe false
      fx(colour(v)) shouldBe TestGif.colours(3)
      fx(v.showBytes(gif(Seq(1, 2)), "image/gif", inMemory = true))
      eventually(v.moves()) shouldBe true
      fx(v.image @= Image.empty)
      fx(player(v) == null) shouldBe true
      fx(v.moves()) shouldBe false
      gone(v)
      val other = view(gif(Seq(0, 1)))
      gone(other)
      fx(player(other) == null) shouldBe true
    }

    "play from a file as from memory" in {
      val address = fx(Files.source(gif(Seq(0, 1)), "image/gif"))
      address should startWith("file:")
      val v = fx {
        val v = new ImageView
        ui.children += v
        v.load(address)
        v
      }
      eventually(player(v) != null && player(v).shown >= 2) shouldBe true
      gone(v)
      fx(Files.release(address))
    }

    "be told nothing in a box taken off the screen" in {
      val box = fx {
        val c = new Container
        ui.children += c
        c
      }
      val v = view(gif(Seq(0, 1)))
      fx {
        ui.children -= v
        box.children += v
      }
      eventually(player(v).shown >= 1) shouldBe true
      fx(ui.children -= box)
      still(v)
      fx(box.dispose())
    }
  }
}
