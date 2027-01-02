package everyui.window

import everyui.{FxSpec, Window}
import everyui.app.AppFront
import everyui.desktop.Desktop
import everyui.render.Platform

/** What is the app's rather than a window's, over several windows in one runtime: whether any of them is in front
  * (`AppFront`), told once as the last goes away and once as the first comes back, whichever was open as it was asked;
  * what each window holds, where the app says so itself (`Window.each`); and the window acting told to a platform that
  * keeps one of its own (`Window.onActing`), each time it changes and no more. Each window is put away and brought back as
  * the platform's signals do it (`Platform.away`, `Platform.resumed`). */
class AppFrontSpec extends FxSpec {
  private var one: Window = null
  private var heard: List[String] = Nil

  override def beforeAll(): Unit = {
    super.beforeAll()
    fx {
      javafx.application.Platform.setImplicitExit(false)
      Desktop.content = () => ()
      one = Window.current
      one.root
      AppFront.onAway(() => heard = heard :+ "away")
      AppFront.onResume(() => heard = heard :+ "back")
    }
  }

  override def afterAll(): Unit = {
    fx(Window.all.filterNot(_ eq one).foreach(_.close()))
    eventually(Window.all.size == 1)
    super.afterAll()
  }

  private def said(f: => Unit): List[String] = fx {
    heard = Nil
    f
    heard
  }
  private def away(w: Window): Unit = w.within(Platform.away())
  private def back(w: Window): Unit = w.within(Platform.resumed())

  "The app in front" should {
    "be its window's, where it has one" in {
      said(away(one)) shouldBe List("away")
      said(back(one)) shouldBe List("back")
    }

    "be any of its windows', one opened later with them" in {
      val two = fx(Desktop.opened("/two"))
      said(away(one)) shouldBe Nil
      said(away(two)) shouldBe List("away")
      said(back(two)) shouldBe List("back")
      said(back(one)) shouldBe Nil
      // the one it was first asked in closed or away, the other still says
      said(away(one)) shouldBe Nil
      fx(two.close())
      eventually(!two.isOpen) shouldBe true
      fx(heard) shouldBe List("away")
      said(back(one)) shouldBe List("back")
    }

    "be so again as a window is opened with the others away" in {
      said(away(one)) shouldBe List("away")
      var three: Window = null
      said { three = Desktop.opened("/three") } shouldBe List("back")
      fx(three.close())
      eventually(!three.isOpen) shouldBe true
      said(back(one)) shouldBe List("back")
    }
  }

  "What the app says each window holds" should {
    "be made in the one acting, and kept for the next" in {
      var made: List[Window] = Nil
      fx(one.within(Window.each(() => made = made :+ Window.current)))
      made shouldBe List(one)
      fx(Window.content.foreach(run => one.within(run())))
      made shouldBe List(one, one)
    }
  }

  "A platform that keeps the window acting" should {
    "be told of each that acts in place of another" in {
      val two = fx(Desktop.opened("/two"))
      var told: List[Window] = Nil
      fx {
        Window.act(one)
        Window.onActing(w => told = told :+ w)
        two.within(two.within(()))
        one.within(())
        Window.act(two)
        Window.onActing(_ => ())
      }
      told shouldBe List(two, one, two)
      fx(two.close())
      eventually(!two.isOpen) shouldBe true
    }
  }
}
