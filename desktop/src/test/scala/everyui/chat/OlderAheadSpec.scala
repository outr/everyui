package everyui.chat

import everyui.async.Task
import everyui.focus.Focus
import everyui.list.VirtualList
import everyui.render.Platform
import everyui.{FxSpec, ui}
import reactify.*

/** How far off a transcript asks for its earlier entries (`Transcript.olderAhead`): within three of its heights of the
  * top while it is scrolled up, or as many as it is told, and within one at rest, so that opening a conversation asks
  * for no more than what shows needs. The clock that says whether it is being scrolled stands still. */
class OlderAheadSpec extends FxSpec {
  private val ada = Participant("u-ada", "Ada")

  // a transcript 700 high, of entries it has drawn none of but the last, asked for how many pages so far
  private def opened[T](test: (Transcript, () => Int) => T): T = {
    var asked = 0
    val entries = Var((0 until 200).toVector.map(i => ChatEntry.message("m" + i, ada, self = false, "Said " + i): ChatEntry))
    val t = fx {
      VirtualList.ticks = () => 1000.0
      val t = new Transcript(entries, Some(() => Task.async[Vector[ChatEntry]](_ => asked += 1)))
      t.dayMarkers @= false
      t.size.width @= 800.0
      t.size.height @= 700.0
      ui.children.clear()
      ui.children += t
      t
    }
    try {
      eventually(t.list.rowAt(199).nonEmpty) shouldBe true
      test(t, () => asked)
    } finally fx {
      VirtualList.ticks = () => Platform.ticks()
      ui.children.clear()
      t.dispose()
      Focus.focused @= None
    }
  }

  "A transcript" should {
    "ask for earlier entries within three of its heights as it is scrolled up" in opened { (t, asked) =>
      fx(t.list.scrollTop(2400.0))
      fx(asked()) shouldBe 0
      fx(t.list.scrollBy(-100.0))
      fx(asked()) shouldBe 0
      fx(t.list.scrollBy(-250.0))
      eventually(asked() == 1) shouldBe true
    }
    "ask only within one at rest" in opened { (t, asked) =>
      fx(t.list.scrollTop(1500.0))
      fx(asked()) shouldBe 0
      fx(t.list.scrollTop(600.0))
      eventually(asked() == 1) shouldBe true
    }
    "ask from as far off as it is told" in opened { (t, asked) =>
      fx(t.olderAhead @= 5.0)
      fx(t.list.scrollTop(3700.0))
      fx(t.list.scrollBy(-300.0))
      eventually(asked() == 1) shouldBe true
    }
  }
}
