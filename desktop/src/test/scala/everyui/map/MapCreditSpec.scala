package everyui.map

import everyui.component.{Component, TextView}
import everyui.image.PictureLoad
import everyui.render.Platform
import reactify.*

/** A map's credit and its provider's mark: the line the source's until the app says another, no tile asked for again as
  * it changes; the mark clear of everything about it, and over it all. */
class MapCreditSpec extends MapSpecs {
  @volatile private var asks = 0

  override def beforeAll(): Unit = {
    super.beforeAll()
    fx {
      PictureLoad.loader = (_, done) => {
        asks += 1
        done(256.0, 256.0)
      }
    }
  }

  override def afterAll(): Unit = {
    fx(PictureLoad.loader = (uri, done) => Platform.loadImage(uri, done))
    super.afterAll()
  }

  private def source(credit: String): TileSource = TileSource((t, _) => picture(t), credit)

  private def under(c: Component): Vector[Component] = c +: c.childComponents.toVector.flatMap(under)
  private def says(m: MapView, words: String): Option[Component] =
    fx(under(m).find { case t: TextView => t.content() == words; case _ => false })

  "A map's credit" should {
    "be the source's until the app says its own, with no tile asked for again" in {
      val m = map()
      val line = fx(Var("Imagery 2026"))
      fx(m.tiles @= Some(source("Tiles by A")))
      onScreen(m) {
        says(m, "Tiles by A").nonEmpty shouldBe true
        fx(m.tiles @= Some(source("Tiles by B")))
        fx(m.attribution()) shouldBe "Tiles by B"
        eventually(fx(m.tilesInFlight == 0 && m.tilesWaiting == 0 && m.tilesDrawn.nonEmpty)) shouldBe true
        val before = asks
        val held = fx(m.tilesHeld)
        fx(m.attribution := line())
        fx(line @= "Imagery 2027")
        fx(m.attribution()) shouldBe "Imagery 2027"
        says(m, "Imagery 2027").nonEmpty shouldBe true
        fx(())
        asks shouldBe before
        fx(m.tilesHeld) shouldBe held
      }
    }
  }

  "A provider's mark" should {
    "stand clear in the corner, named, the scale bar and a legend above it" in {
      val m = map()
      val logo = fx(box(60.0, 18.0))
      val key = fx(box(80.0, 40.0))
      onScreen(m) {
        def ruler = m.childComponents.find(_.isInstanceOf[ScaleBar]).get
        val alone = fx(ruler.position.top())
        fx {
          m.legend @= Some(key)
          m.legendCorner @= MapCorner.BottomLeft
          m.markLabel @= "Example Maps"
          m.mark @= Some(logo)
        }
        val holder = fx(logo.parent().get)
        fx(holder.position.left()) shouldBe 10.0
        fx(holder.position.top()) shouldBe 384.0 - 5.0 - 18.0
        fx(holder.semantics().label) shouldBe "Example Maps"
        fx(m.childComponents.last eq holder) shouldBe true
        fx(ruler.position.top() + ruler.size.height()) should be <= 384.0 - 5.0 - 18.0 - 10.0
        fx(key.position.top() + key.size.height()) should be <= fx(ruler.position.top())
        fx(m.mark @= None)
        fx(ruler.position.top()) shouldBe alone
      }
    }
    "leave the map a named group" in {
      val m = map()
      onScreen(m) {
        fx(m.semantics().role) shouldBe "group"
        fx(m.semantics().label) shouldBe "Map"
        fx(m.label @= "Wells in Kay County")
        fx(m.semantics().label) shouldBe "Wells in Kay County"
      }
    }
  }
}
