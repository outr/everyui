package everyui.image

import everyui.chat.{Avatar, Participant}
import everyui.component.{Container, ImageView, TextView}
import everyui.render.Platform
import everyui.{FxSpec, ui}
import org.scalatest.BeforeAndAfterEach
import reactify.*

import java.io.File

/** A picture that failed is asked for again by itself (`PictureLoad`), on an Avatar and an ImageView: after the waits
  * (2 s, 5 s, …), at once as the network comes back and as the app comes back to the front, and only while it is on the
  * screen; never once it has loaded, only a few times more where the server says it is not there, and no more once its
  * address changes or it is disposed of. The loader and the timer are the spec's (`PictureLoad.loader`,
  * `PictureLoad.after`), so what is asked when is the loads' own doing, whatever a busy machine makes of real time. */
class PictureLoadSpec extends FxSpec with BeforeAndAfterEach {
  // what each of the spec's addresses answers ("ok", "fail", "missing") and how many times each was asked for
  @volatile private var modes: Map[String, String] = Map.empty
  @volatile private var asks: Map[String, Int] = Map.empty
  // the time, and the waits set, each with when it falls due
  @volatile private var now = 0.0
  @volatile private var due: Vector[(Double, () => Unit)] = Vector.empty

  override def beforeAll(): Unit = {
    super.beforeAll()
    fx {
      PictureLoad.loader = (uri, done) => modes.get(uri) match {
        case Some(mode) =>
          asks = asks.updated(uri, asks.getOrElse(uri, 0) + 1)
          if (mode == "ok") done(40.0, 40.0)
          else {
            if (mode == "missing") PictureLoad.missing(uri)
            done(0.0, 0.0)
          }
        case None => Platform.loadImage(uri, done)
      }
      PictureLoad.after = (seconds, f) => due = due :+ (now + seconds -> f)
    }
  }

  override def afterAll(): Unit = {
    fx {
      PictureLoad.loader = (uri, done) => Platform.loadImage(uri, done)
      PictureLoad.after = (seconds, f) => Platform.after(seconds, f)
      ui.children.clear()
    }
    super.afterAll()
  }

  // each test from the time 0, nothing waiting: what an earlier one set (for what it disposed of) does not run in it
  override def beforeEach(): Unit = {
    super.beforeEach()
    fx {
      now = 0.0
      due = Vector.empty
    }
  }

  /** `seconds` passed, each wait due by then run in the order it falls due. */
  private def pass(seconds: Double): Unit = fx {
    val until = now + seconds
    var running = true
    while (running) {
      val next = due.filter(_._1 <= until).sortBy(_._1).headOption
      next match {
        case Some(w) =>
          due = due.filterNot(_ eq w)
          now = w._1
          w._2()
        case None => running = false
      }
    }
    now = until
  }

  private var made = 0

  /** A new address of the spec's, a 40px picture as a file's URL, answering `mode`. */
  private def address(mode: String): String = {
    made += 1
    val dir = new File("target/pictureload")
    dir.mkdirs()
    val file = new File(dir, "p" + made.toString + ".png")
    val image = new java.awt.image.BufferedImage(40, 40, java.awt.image.BufferedImage.TYPE_INT_ARGB)
    javax.imageio.ImageIO.write(image, "png", file)
    val url = "file://" + file.getAbsolutePath
    modes = modes.updated(url, mode)
    url
  }

  private def asked(url: String): Int = asks.getOrElse(url, 0)

  private def face(url: String): Avatar = fx {
    ui.children.clear()
    val f = new Avatar(Participant("p-ada", "Ada", Some(url)), 32.0)
    ui.children += f
    f
  }

  private def letter(f: Avatar): TextView = f.childComponents.collectFirst { case t: TextView => t }.get

  "A picture that failed" should {
    "be asked for again after each wait, and shown once it loads" in {
      val url = address("fail")
      val f = face(url)
      asked(url) shouldBe 1
      fx(f.pictureFailed()) shouldBe true
      fx(f.pictureLoaded()) shouldBe false
      pass(1.9)
      asked(url) shouldBe 1
      pass(0.2)
      asked(url) shouldBe 2
      pass(4.8)
      asked(url) shouldBe 2
      pass(0.2)
      asked(url) shouldBe 3
      modes = modes.updated(url, "ok")
      pass(15.0)
      asked(url) shouldBe 4
      fx(f.pictureLoaded()) shouldBe true
      fx(f.pictureFailed()) shouldBe false
      fx(letter(f).visible()) shouldBe false
      fx(f.dispose())
    }

    "wait 2, 5, 15, 30 and 60 s, then five minutes between tries" in {
      PictureLoad.waits shouldBe List(2.0, 5.0, 15.0, 30.0, 60.0)
      (1 to 7).map(PictureLoad.waitAfter) shouldBe Vector(2.0, 5.0, 15.0, 30.0, 60.0, 300.0, 300.0)
      val url = address("fail")
      val f = face(url)
      pass(2.0 + 5.0 + 15.0 + 30.0 + 60.0)
      asked(url) shouldBe 6
      pass(299.0)
      asked(url) shouldBe 6
      pass(1.0)
      asked(url) shouldBe 7
      fx(f.dispose())
    }

    "be asked for at once as the network comes back" in {
      val url = address("fail")
      val f = face(url)
      asked(url) shouldBe 1
      fx(Platform.networkIs(false))
      asked(url) shouldBe 1
      modes = modes.updated(url, "ok")
      fx(Platform.networkIs(true))
      asked(url) shouldBe 2
      fx(f.pictureLoaded()) shouldBe true
      // and the wait that was set for it does nothing
      pass(10.0)
      asked(url) shouldBe 2
      fx(f.dispose())
    }

    "be asked for at once as the app comes back to the front, and not while it is away" in {
      val url = address("fail")
      val f = face(url)
      fx(Platform.away())
      fx(f.isActive()) shouldBe false
      pass(30.0)
      asked(url) shouldBe 1
      modes = modes.updated(url, "ok")
      fx(Platform.resumed())
      fx(())
      asked(url) shouldBe 2
      fx(f.pictureLoaded()) shouldBe true
      fx(f.dispose())
    }

    "wait while it is hidden, and be asked for as it is shown again where a try fell due" in {
      val url = address("fail")
      val f = face(url)
      fx(f.visible @= false)
      pass(10.0)
      asked(url) shouldBe 1
      fx(f.visible @= true)
      fx(())
      asked(url) shouldBe 2
      fx(f.dispose())
    }

    "be asked for again only a few times where the server says it is not there, and again as the app comes back" in {
      val url = address("missing")
      val f = face(url)
      pass(10000.0)
      asked(url) shouldBe 1 + PictureLoad.missingRetries
      fx(f.pictureFailed()) shouldBe true
      // the network's coming back does not give it another round
      fx(Platform.networkIs(false))
      fx(Platform.networkIs(true))
      asked(url) shouldBe 1 + PictureLoad.missingRetries
      // the app's return to the front does
      fx(Platform.away())
      fx(Platform.resumed())
      fx(())
      asked(url) shouldBe 2 + PictureLoad.missingRetries
      pass(10000.0)
      asked(url) shouldBe 2 + PictureLoad.missingRetries * 2
      fx(f.dispose())
    }

    "be asked for again by the app's word that its server is back" in {
      val url = address("fail")
      val f = face(url)
      fx(PictureLoad.again())
      asked(url) shouldBe 2
      fx(f.dispose())
    }

    "be asked for no more once it is disposed of" in {
      val url = address("fail")
      val f = face(url)
      fx(f.dispose())
      pass(1000.0)
      fx(Platform.networkIs(false))
      fx(Platform.networkIs(true))
      fx(PictureLoad.again())
      asked(url) shouldBe 1
    }

    "be asked for no more once the address changes, the new one starting afresh" in {
      val first = address("fail")
      val second = address("fail")
      val who = Var(Participant("p-ada", "Ada", Some(first)))
      val f = fx {
        ui.children.clear()
        val made = new Avatar(who(), 32.0)
        ui.children += made
        made
      }
      pass(2.0)
      asked(first) shouldBe 2
      fx(who @= who().copy(avatar = Some(second)))
      asked(second) shouldBe 1
      fx(f.pictureFailed()) shouldBe true
      // the new one's own waits, from the first
      pass(2.0)
      asked(second) shouldBe 2
      pass(1000.0)
      asked(first) shouldBe 2
      fx(f.dispose())
    }
  }

  "A picture that loaded" should {
    "never be asked for again" in {
      val url = address("ok")
      val f = face(url)
      asked(url) shouldBe 1
      fx(f.pictureLoaded()) shouldBe true
      fx(f.pictureFailed()) shouldBe false
      pass(1000.0)
      fx(Platform.networkIs(false))
      fx(Platform.networkIs(true))
      fx(Platform.away())
      fx(Platform.resumed())
      fx(PictureLoad.again())
      fx(())
      asked(url) shouldBe 1
      fx(f.dispose())
    }
  }

  "An ImageView given a source" should {
    "show it once a try loads it, saying how it stands" in {
      val url = address("fail")
      val view = fx {
        ui.children.clear()
        val v = new ImageView
        ui.children += v
        v.load(url)
        v
      }
      fx(view.pictureFailed()) shouldBe true
      fx(view.image().source) shouldBe ""
      modes = modes.updated(url, "ok")
      pass(2.0)
      asked(url) shouldBe 2
      fx(view.pictureLoaded()) shouldBe true
      fx(view.image().source) shouldBe url
      fx(view.image().width) shouldBe 40.0
      fx(view.dispose())
    }

    "size itself as it loads, made by ImageView(source, height)" in {
      val url = address("fail")
      val view = fx {
        ui.children.clear()
        val v = ImageView(url, 20.0)
        ui.children += v
        v
      }
      fx(view.size.width()) shouldBe 0.0
      fx(view.size.height()) shouldBe 20.0
      modes = modes.updated(url, "ok")
      pass(2.0)
      fx(view.size.width()) shouldBe 20.0
      fx(view.size.height()) shouldBe 20.0
      fx(view.dispose())
    }

    "be off the list of those asked again once it is off the screen" in {
      val url = address("fail")
      val box = fx {
        ui.children.clear()
        val b = new Container
        val v = new ImageView
        b.children += v
        ui.children += b
        v.load(url)
        b
      }
      fx(PictureLoad.failingCount) should be >= 1
      val before = fx(PictureLoad.failingCount)
      fx(ui.children -= box)
      fx(PictureLoad.failingCount) shouldBe before - 1
      fx(box.dispose())
    }
  }
}
