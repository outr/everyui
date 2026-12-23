package everyui.push

import everyui.async.Task
import everyui.background.{Background, BackgroundApp}
import org.scalatest.matchers.should.Matchers
import org.scalatest.wordspec.AnyWordSpec

/** What a press on a notice does in the app that shows it (`Notice.clicked`): the `onClick` it was shown with, or its
  * own `tap` in its place, an action run by the app's BackgroundApp with the notice's tag. */
class NoticeTapSpec extends AnyWordSpec with Matchers {
  "A press on a notice" should {
    "run what it was shown with where it has no tap of its own" in {
      var clicked = 0
      Notice.clicked(Notice("Hi"), () => clicked += 1)()
      clicked shouldBe 1
    }
    "run its own tap in its place" in {
      var clicked = 0
      var heard = Vector.empty[(String, String, Map[String, String])]
      Background.forget()
      try {
        Background.start(new BackgroundApp {
          override def onNoticeAction(notice: String, action: String, args: Map[String, String]): Task[Unit] =
            Task { heard = heard :+ ((notice, action, args)) }
        })
        val notice = Notice("Hi", tag = "sync", tap = Some(NoticeTap.RunAction("pause", Map("n" -> "1"))))
        Notice.clicked(notice, () => clicked += 1)()
        heard shouldBe Vector(("sync", "pause", Map("n" -> "1")))
        clicked shouldBe 0
      }
      finally Background.forget()
    }
  }
}
