package everyui.seam

import everyui.app.screen.UIScreen
import everyui.component.{Component, Container, SectionCard, Switch, TextInput}
import everyui.event.{Key, KeyEvent}
import everyui.FxSpec
import everyui.slider.Slider
import reactify.Var

/** What Phase 2's keys and travel cost unused: an arrow asking a container that states nothing where it goes
  * (`Container.travelFrom`, the travel EveryUI follows by default) allocates nothing, nor does a kind's keys asked
  * among some of its commands (`Keys.findAmong`, a screen's keys but its Back); and the kinds given keys make none of
  * them until a key asks (a slider, a switch, a card, a field: their `keys` made lazily). */
class KeysRestCostSpec extends FxSpec {
  private def allocated(f: => Unit): Long = fx {
    val bean = java.lang.management.ManagementFactory.getThreadMXBean.asInstanceOf[com.sun.management.ThreadMXBean]
    val before = bean.getCurrentThreadAllocatedBytes
    f
    bean.getCurrentThreadAllocatedBytes - before
  }

  // the least of three runs of 200,000 asks, warmed first
  private def least(ask: () => Unit): Long = {
    def asked(): Unit = {
      var i = 0
      while (i < 200000) {
        ask()
        i += 1
      }
    }
    allocated(asked())
    math.min(allocated(asked()), math.min(allocated(asked()), allocated(asked())))
  }

  "Phase 2's seams unused" should {
    "allocate nothing as an arrow or a key asks them, 200,000 times each" in {
      val (box, from, keys) = fx {
        val box = new Container
        val from = new Container
        box.children += from
        (box, from, Keys[UIScreen]())
      }
      val e = KeyEvent(Key.Other, "B")
      val among: KeyCommand[UIScreen] => Boolean = _ => true
      List[(String, () => Unit)](
        "a container's travel" -> (() => box.travelFrom(Key.ArrowDown, from)),
        "Keys.findAmong" -> (() => keys.findAmong(e, null, among))).foreach { case (name, ask) =>
        val bytes = least(ask)
        info(name + ", asked 200,000 times: " + bytes.toString + " bytes allocated")
        withClue(name + ": ")(bytes should be < 512L)
      }
    }

    "make no keys for a kind until a key asks" in {
      def keysMade(c: AnyRef): Boolean = {
        // a lazy val's field: null until it is first read
        var cls: Class[?] = c.getClass
        var made: Option[Boolean] = None
        while (made.isEmpty && cls != null) {
          cls.getDeclaredFields.find(f => f.getName.startsWith("keys$lzy") && !java.lang.reflect.Modifier.isStatic(f.getModifiers)).foreach { f =>
            f.setAccessible(true)
            made = Some(f.get(c) != null)
          }
          cls = cls.getSuperclass
        }
        made.getOrElse(true)
      }
      val made = fx(List[Component](new Slider(Var(0.0)), new Switch("On"), new SectionCard(Var(true)),
        new TextInput("Name")))
      made.foreach(c => withClue(c.kind + ": ")(fx(keysMade(c)) shouldBe false))
      // asked once, made
      fx(made.head.asInstanceOf[Slider].keys)
      fx(keysMade(made.head)) shouldBe true
    }
  }
}
