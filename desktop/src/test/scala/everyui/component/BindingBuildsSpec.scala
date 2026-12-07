package everyui.component

import everyui.motion.{Keyframe, Track}
import everyui.{FxSpec, ui}
import reactify.*

/** A children binding that makes what it shows (`children := { ... new Container ... }`, a page's loader) is worked out
  * once for each change to what it reads, whatever placing what it made reads: where each one sits, whether it is in a
  * window, sizes. NaboTV's Home, picking a profile, made a loader whose parts move in such a binding: placing it read the
  * parent of the box it was in, the binding depended on that, and putting the box in its place ran it again, without
  * end, on every platform (on iOS, Apple's review saw the app killed by its watchdog). */
class BindingBuildsSpec extends FxSpec {
  private def spin(): Track = Track(Track.Opacity, 1.0, List(Keyframe(0.0, 0.0), Keyframe(1.0, 1.0)))

  /** A page whose children are bound to a box made for each change of `message`, holding a loader whose part moves
    * where `moving`: how many times the binding ran for its first value and one change, the boxes it made, and what
    * it depends on after. */
  private def run(moving: Boolean): (Int, Vector[Container], List[Val[?]], Container, Var[String]) = {
    val message = Var("loading")
    var runs = 0
    var made = Vector.empty[Container]
    val page = fx {
      val p = new Container {
        size.width @= 400.0
        size.height @= 400.0
      }
      ui.children.clear()
      ui.children += p
      p
    }
    fx {
      page.children := {
        runs += 1
        message()
        val loader = new Container {
          private val part = new Container {
            size.width @= 10.0
            size.height @= 10.0
            if (moving) motion @= List(spin())
          }
          private val frame = new Container {
            size.width @= 300.0
            size.height @= 176.0
          }
          size.width := 300.0
          size.height := 176.0
          frame.children ++= List(part, new Container)
          children ++= List(frame)
        }
        loader.position.left := math.max(0.0, (page.size.width() - 300.0) / 2.0)
        val box = new Container {
          size.width := math.max(page.size.width(), 300.0)
          size.height := 224.0
          children += loader
        }
        made :+= box
        // (a binding that ran on without end stops here, for the spec to say so rather than hang)
        if (runs > 20) Vector.empty else Vector(box)
      }
    }
    fx(message @= "still loading")
    (runs, made, fx(page.children.references.toList), page, message)
  }

  "A children binding making what it shows" should {
    "run once for each change, with a moving loader in what it makes" in {
      val (runs, made, references, page, message) = run(moving = true)
      try {
        runs shouldBe 2
        made.exists(m => references.exists(_ eq m.parent)) shouldBe false
        fx(page.children().map(_.parent().exists(_ eq page))) shouldBe Vector(true)
      } finally fx(ui.children.clear())
    }
    "run once for each change, with nothing moving in what it makes" in {
      val (runs, made, references, page, message) = run(moving = false)
      try {
        runs shouldBe 2
        made.exists(m => references.exists(_ eq m.parent)) shouldBe false
        // what it reads itself, and nothing placing what it made read
        references.exists(_ eq message) shouldBe true
        references.exists(r => made.exists(m => r eq m.children)) shouldBe false
      } finally fx(ui.children.clear())
    }
  }
}
