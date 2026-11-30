package everyui.kit

import everyui.component.{Component, Container}
import everyui.motion.{Keyframe, Track}
import everyui.render.Host
import everyui.{FxSpec, ui}
import javafx.scene.CacheHint
import javafx.stage.Stage

/** A small node's endless motion changes it 30 times a second, and a turning node is turned as a picture: a busy glyph
  * on JavaFX laid its words out again at each angle and drew a pulse for each of 60 changes a second. A small spinner's
  * turn steps by twelfths of 30 degrees (a 30th of a turn each), whatever the machine's load, never more than 30 times a
  * second; a large one turns smoothly between; each is cached as a picture to turn while it turns, and given back to
  * the app's own caching as its motion is taken away. The window is shown (under Xvfb when the specs run). */
class MotionPaceSpec extends FxSpec {
  private var stage: Stage = null

  override def beforeAll(): Unit = {
    super.beforeAll()
    fx {
      ui.children.clear()
      javafx.application.Platform.setImplicitExit(false)
      stage = new Stage()
      stage.setScene(Host.scene)
      stage.show()
    }
  }

  override def afterAll(): Unit = {
    fx {
      ui.children.clear()
      stage.hide()
      stage.setScene(null)
    }
    super.afterAll()
  }

  private val turn = List(Track(Track.Rotation, 1.0, List(Keyframe(0.0, 0.0), Keyframe(1.0, 2.0 * math.Pi))))

  /** A box `side` across on the screen, turning once a second. */
  private def turning(side: Double): Container = fx {
    ui.children.clear()
    val c = new Container {
      position.left @= 40.0
      position.top @= 60.0
      size.width @= side
      size.height @= side
      backgroundColor @= everyui.Color.fromHex("#3366cc")
    }
    ui.children += c
    c.motion @= turn
    c
  }

  /** The angles `c` is drawn at over `ms`, as JavaFX is told them. */
  private def angles(c: Component, ms: Long): Vector[Double] = {
    val seen = new java.util.concurrent.ConcurrentLinkedQueue[Double]()
    val heard: javafx.beans.value.ChangeListener[Number] = (_, _, v) => seen.add(v.doubleValue)
    fx(c.node.fx.rotateProperty.addListener(heard))
    Thread.sleep(ms)
    fx(c.node.fx.rotateProperty.removeListener(heard))
    seen.toArray.toVector.map(_.asInstanceOf[Double])
  }
  private def onStep(a: Double): Boolean = math.abs(a / 12.0 - math.round(a / 12.0)) < 1e-6

  "A small node's motion" should {
    "change it at most 30 times a second, a 30th of a turn at a time, turned as a picture" in {
      val c = turning(16.0)
      fx(c.node.fx.isCache) shouldBe true
      fx(c.node.fx.getCacheHint) shouldBe CacheHint.ROTATE
      val seen = angles(c, 1000L)
      seen should not be empty
      seen.size should be <= 31
      all(seen.map(onStep)) shouldBe true
      fx(c.motion @= Nil)
      fx(c.node.fx.isCache) shouldBe false
      fx(c.node.fx.getCacheHint) shouldBe CacheHint.DEFAULT
    }
  }

  "A large node's motion" should {
    "turn it smoothly, between the 30ths, turned as a picture too" in {
      val c = turning(48.0)
      fx(c.node.fx.isCache) shouldBe true
      val seen = angles(c, 1000L)
      seen.count(a => !onStep(a)) should be > 0
      fx(c.motion @= Nil)
      fx(c.node.fx.isCache) shouldBe false
    }
  }
}
