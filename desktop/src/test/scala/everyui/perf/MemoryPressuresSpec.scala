package everyui.perf

import everyui.component.ImageView
import everyui.image.{Image, ImageBudget}
import everyui.render.{HeapWatch, Platform}
import everyui.{FxSpec, MemoryPressure, ui}

/** Memory pressure (`Platform.onMemoryPressure`, `MemoryPressures`): EveryUI's caches let go before the app is told,
  * each cache and each listener on its own (one that throws is reported, the rest go on), a pressure no stronger than
  * one told a moment before not told again, a stronger one told at once; the pictures `ImageBudget` keeps out of sight
  * let go with them. On the desktop the JVM's tenured heap is watched (`HeapWatch`): its pool found, and what a
  * collection leaves in it read as a moderate pressure past 85% and a critical one past 95%. */
class MemoryPressuresSpec extends FxSpec {
  private def fresh(): Unit = fx {
    MemoryPressures.forget()
    MemoryPressures.quietMs = 5000.0
  }

  override def afterAll(): Unit = {
    fx {
      MemoryPressures.forget()
      ui.children.clear()
      ImageBudget.trim()
      ImageBudget.megabytes @= ImageBudget.byDevice()
    }
    super.afterAll()
  }

  "Memory pressure" should {
    "let EveryUI's caches go before the app is told, and tell what listens the level" in {
      fresh()
      var said: List[String] = Nil
      val uncache = fx(MemoryPressures.cache(level => said = said :+ ("cache " + MemoryPressures.name(level))))
      val unlisten = fx(Platform.onMemoryPressure(level => said = said :+ ("app " + MemoryPressures.name(level))))
      fx(MemoryPressures.press(MemoryPressure.Moderate))
      said shouldBe List("cache moderate", "app moderate")
      fx((MemoryPressures.pressed, MemoryPressures.last)) shouldBe (1, Some(MemoryPressure.Moderate))
      fx {
        uncache()
        unlisten()
      }
    }
    "not tell a pressure no stronger than one told a moment before, and tell a stronger one at once" in {
      fresh()
      var told: List[MemoryPressure] = Nil
      val unlisten = fx(MemoryPressures.listen(level => told = told :+ level))
      fx {
        MemoryPressures.press(MemoryPressure.Moderate)
        MemoryPressures.press(MemoryPressure.Moderate)
        MemoryPressures.press(MemoryPressure.Critical)
        MemoryPressures.press(MemoryPressure.Moderate)
        MemoryPressures.press(MemoryPressure.Critical)
      }
      told shouldBe List(MemoryPressure.Moderate, MemoryPressure.Critical)
      // with no quiet time, each is told
      fx {
        MemoryPressures.quietMs = 0.0
        MemoryPressures.press(MemoryPressure.Moderate)
      }
      told shouldBe List(MemoryPressure.Moderate, MemoryPressure.Critical, MemoryPressure.Moderate)
      fx(unlisten())
    }
    "go on past a listener that throws" in {
      fresh()
      var heard = false
      val first = fx(MemoryPressures.listen(_ => throw new IllegalStateException("a listener's own failure")))
      val second = fx(MemoryPressures.listen(_ => heard = true))
      fx(MemoryPressures.press(MemoryPressure.Critical))
      heard shouldBe true
      fx {
        first()
        second()
      }
    }
    "stop telling a listener once it is stopped" in {
      fresh()
      var times = 0
      val unlisten = fx(MemoryPressures.listen(_ => times += 1))
      fx(unlisten())
      fx(MemoryPressures.press(MemoryPressure.Critical))
      times shouldBe 0
    }
    "let go of the pictures kept out of sight" in {
      fresh()
      fx {
        ui.children.clear()
        ImageBudget.trim()
        ImageBudget.megabytes @= 1.0
        ImageBudget.seenMs = 0.0
      }
      val v = fx {
        val v = new ImageView
        v.image @= new Image("/images/pressure.png", 100.0, 100.0)
        ui.children += v
        v
      }
      fx(v.holding @= false)
      fx(ImageBudget.keptCount) shouldBe 1
      fx(MemoryPressures.press(MemoryPressure.Moderate))
      fx(ImageBudget.keptCount) shouldBe 0
      fx(v.drawnSource) shouldBe ""
      fx {
        ui.children.clear()
        ImageBudget.seenMs = 100.0
      }
    }
  }

  "The desktop's heap watch" should {
    "find the tenured pool, one that takes a collection usage threshold" in {
      val pool = HeapWatch.tenured()
      pool should not be empty
      pool.get.isCollectionUsageThresholdSupported shouldBe true
    }
    "read what a collection leaves as moderate past 85% and critical past 95%" in {
      HeapWatch.level(86L, 100L) shouldBe MemoryPressure.Moderate
      HeapWatch.level(95L, 100L) shouldBe MemoryPressure.Critical
      HeapWatch.level(99L, 100L) shouldBe MemoryPressure.Critical
    }
  }
}
