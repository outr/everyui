package everyui.monaco

import everyui.render.PageProbe

/** Monaco's page loaded by two web views at once, again and again: each has all its scripts run (the channel, and the
  * bridge after it, which answers the app) by the time it is taken as loaded, though WebKit says one of the two is done
  * with its reading stopped at one of them, nearly every time (`FxWebGuest`). Without the bridge an editor waited for its
  * answer for good. */
class MonacoPageSpec extends MonacoFxSpec {
  "Two web views loading Monaco's page at once" should {
    "each have all of its scripts run" in {
      val said = (1 to 80).flatMap { _ =>
        val two = fx(List.fill(2)(new PageProbe(Monaco.site)))
        eventually(60.0)(two.forall(_.loaded)) shouldBe true
        fx {
          val said = two.map(_.typeOf("monacoBridge"))
          two.foreach(_.release())
          said
        }
      }
      said.distinct shouldBe Vector("object")
    }
  }
}
