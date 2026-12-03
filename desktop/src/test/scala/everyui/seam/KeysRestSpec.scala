package everyui.seam

import everyui.chart.{ChartTable, ChartTableView}
import everyui.color.{ColorArea, ColorSlider, Hsv}
import everyui.component.*
import everyui.emoji.EmojiPicker
import everyui.event.{Key, KeyEvent, Keys as KeyNames}
import everyui.focus.Focus
import everyui.keymap.Chord
import everyui.kit.{ScaleControl, SearchField}
import everyui.slider.{RangeSlider, Slider, SliderKey}
import everyui.text.CompletionList

import everyui.{FxSpec, ui}
import reactify.*

/** The rest of the kinds' keys as commands (`Keys`, Phase 2): sliders and a range's thumbs, the colour area and its
  * sliders, the emoji picker's grid, a section card's toggle, a chart table's buttons, a field's and a search field's
  * keys (heard, not kept, as before), a field's list of completions, a switch, the scale control and an embed: each
  * kind's default, rebound for every one of the kind, unbound on one alone and put back. */
class KeysRestSpec extends FxSpec {
  private def ev(name: String, shift: Boolean = false): KeyEvent =
    KeyEvent(KeyNames.of(name), name, ctrl = false, meta = false, alt = false, shift = shift)

  private def press(name: String, shift: Boolean = false): Boolean = fx(Focus.handBack(name, shift = shift))

  private def takes(c: Component, e: KeyEvent): Boolean = fx(c.keysFor(e).nonEmpty)

  private def onScreen[T](c: Component)(test: => T): T = {
    fx {
      ui.children.clear()
      Focus.focused @= None
      c.position.left @= 40.0
      c.position.top @= 40.0
      ui.children += c
    }
    try test finally fx {
      while (Modal.showing) Modal.close()
      ui.children.clear()
      Focus.focused @= None
    }
  }

  /** `id` on `keys` (a kind's) with its default `key` taken on `part`, then rebound for every one of the kind to J (the
    * default passing on), then unbound on the one instance `own` (J passing on there too), each put back after. */
  private def rebinds[C](keys: Keys[C], own: Keys[C], id: String, part: () => Component, key: KeyEvent): Unit = {
    withClue(id + " by default: ")(takes(part(), key) shouldBe true)
    try {
      fx(keys.rebind(id, Chord("J")))
      withClue(id + " rebound: ")(takes(part(), key) shouldBe false)
      withClue(id + " on J: ")(takes(part(), ev("j")) shouldBe true)
      fx(own.unbind(id))
      withClue(id + " unbound here: ")(takes(part(), ev("j")) shouldBe false)
      fx(own.reset(id))
      takes(part(), ev("j")) shouldBe true
    } finally fx(keys.reset(id))
    takes(part(), key) shouldBe true
  }

  "A slider" should {
    "step by its arrows along it (the words' way), page, go to its ends, and leave the arrows across it" in {
      val v = Var(50.0)
      val s = fx(new Slider(v, 0.0, 100.0, step = 1.0))
      onScreen(s) {
        fx(s.focus())
        press("ArrowRight") shouldBe true
        v() shouldBe 51.0
        press("ArrowLeft", shift = true) shouldBe true
        v() shouldBe 50.0
        press("PageUp") shouldBe true
        v() shouldBe 60.0
        press("End") shouldBe true
        v() shouldBe 100.0
        press("Home") shouldBe true
        v() shouldBe 0.0
        takes(s, ev("ArrowUp")) shouldBe false
        // right to left, the arrow the words run towards is Left
        fx(everyui.i18n.Direction.rtl @= true)
        try {
          press("ArrowLeft") shouldBe true
          v() shouldBe 1.0
        } finally fx(everyui.i18n.Direction.rtl @= false)
        rebinds(Slider.keys, s.keys, "slider.on", () => s, ev("ArrowRight"))
        rebinds(Slider.keys, s.keys, "slider.end", () => s, ev("End"))
        // disabled, it keeps nothing
        fx(s.disabled @= true)
        takes(s, ev("ArrowRight")) shouldBe false
      }
    }

    "move a range's thumb, OK going to the other, a range's keys following a slider's" in {
      val (lo, hi) = (Var(20.0), Var(80.0))
      val r = fx(new RangeSlider(lo, hi, 0.0, 100.0, step = 1.0, minGap = 10.0))
      onScreen(r) {
        fx(r.startThumb.focus())
        press("ArrowRight") shouldBe true
        lo() shouldBe 21.0
        press("Enter") shouldBe true
        fx(Focus.focused().exists(_ eq r.endThumb)) shouldBe true
        press("Home") shouldBe true
        hi() shouldBe 31.0
        rebinds(RangeSlider.keys, r.keys, "range.other", () => r.startThumb, ev("Enter"))
        // a slider's rebound for every slider is a range's too
        fx(Slider.keys.rebind("slider.on", Chord("L")))
        try {
          takes(r.endThumb, ev("ArrowRight")) shouldBe false
          takes(r.endThumb, ev("l")) shouldBe true
        } finally fx(Slider.keys.reset("slider.on"))
      }
    }
  }

  "The colour area and a colour slider" should {
    "move saturation and value by the arrows, ten times with Shift, and the slider its value" in {
      val hsv = Var(Hsv(0.0, 0.5, 0.5))
      val area = fx(new ColorArea(hsv, 200.0, 120.0))
      onScreen(area) {
        fx(area.focus())
        press("ArrowRight") shouldBe true
        hsv().saturation shouldBe 0.51 +- 1e-9
        press("ArrowUp", shift = true) shouldBe true
        hsv().value shouldBe 0.6 +- 1e-9
        press("Home") shouldBe true
        hsv().saturation shouldBe 0.0
        rebinds(ColorArea.keys, area.keys, "color.right", () => area, ev("ArrowRight"))
      }
      var at = 0.5
      val slider = fx(new ColorSlider("Hue", 200.0, at, Nil, everyui.Color.White, "")(v => at = v))
      onScreen(slider) {
        fx(slider.focus())
        press("ArrowRight", shift = true) shouldBe true
        at shouldBe 0.6 +- 1e-9
        press("End") shouldBe true
        at shouldBe 1.0
        takes(slider, ev("ArrowUp")) shouldBe false
        rebinds(ColorSlider.keys, slider.keys, "colorSlider.left", () => slider, ev("ArrowLeft"))
      }
    }
  }

  "The emoji picker" should {
    "move the light through its grid by the arrows, Up from the first row back to the field, Enter choosing" in {
      val p = fx {
        val p = new EmojiPicker()
        p.category @= 0
        p
      }
      var chosen = List.empty[String]
      p.chosen.attach(e => chosen = chosen :+ e)
      onScreen(p) {
        fx(p.focus())
        press("ArrowDown") shouldBe true
        val grid = fx(Focus.focused().get)
        fx(grid.kind) should not be "SearchField"
        press("ArrowRight") shouldBe true
        press("Enter") shouldBe true
        chosen.size shouldBe 1
        // Up from the first row: back to the field
        press("ArrowUp") shouldBe true
        fx(Focus.focused().map(_.kind)) shouldBe Some("SearchField")
        press("ArrowDown") shouldBe true
        rebinds(EmojiPicker.keys, p.keys, "emoji.choose", () => grid, ev("Enter"))
      }
    }
  }

  "A section card's toggle" should {
    "open and close on Space, heard and left to go on, as before" in {
      val card = fx {
        val c = new SectionCard(Var(true))
        c.title @= "Tasks"
        c.size.width @= 300.0
        c
      }
      onScreen(card) {
        fx(card.toggle.focus())
        // heard, not kept: the focus layer leaves Space to the platform as it always did
        press("Space") shouldBe false
        card.open() shouldBe false
        fx(card.keys.unbind("section.toggle"))
        press("Space")
        card.open() shouldBe false
        fx(card.keys.reset("section.toggle"))
        fx(SectionCard.keys.rebind("section.toggle", Chord("T")))
        try {
          press("Space")
          card.open() shouldBe false
          press("t")
          card.open() shouldBe true
        } finally fx(SectionCard.keys.reset("section.toggle"))
      }
    }
  }

  "A chart table's row buttons" should {
    "do what the row leads to on Space" in {
      var acted = 0
      val table = fx(new ChartTableView(ChartTable(Vector("Name", "Value"), Vector(Vector("A", "1"))),
        i => Some(() => acted += 1)))
      onScreen(table) {
        val button = fx(Focus.candidates(table).head)
        fx(button.focus())
        press("Space") shouldBe true
        acted shouldBe 1
        rebinds(ChartTableView.pressKeys, table.pressKeys, "chartTable.press", () => button, ev(" "))
      }
    }
  }

  "A field and a search field" should {
    "submit on Enter while typed in, heard on its keys and left to the platform's field" in {
      val input = fx(new TextInput("Name"))
      var sent = List.empty[String]
      input.submitted.attach(v => sent = sent :+ v)
      onScreen(input) {
        fx {
          input.value @= "Ada"
          input.editing @= true
          input.event.key.down @= ev("Enter")
        }
        sent shouldBe List("Ada")
        // an app's own submit chord for this field alone
        fx(input.keys.rebind("input.submit", Chord("Enter", primary = true)))
        fx(input.event.key.down @= ev("Enter"))
        sent shouldBe List("Ada")
        val mac = everyui.render.Platform.commandKey()
        fx(input.event.key.down @= KeyEvent(Key.Enter, "Enter", ctrl = !mac, meta = mac, alt = false, shift = false))
        sent shouldBe List("Ada", "Ada")
        fx(input.keys.reset("input.submit"))
      }
      val search = fx(new SearchField("Find"))
      onScreen(search) {
        fx(search.focus())
        fx(search.value @= "cats")
        // Escape empties it, kept while it holds something, as before
        press("Escape") shouldBe true
        search.value() shouldBe ""
        fx(search.value @= "dogs")
        fx(search.keys.unbind("search.clear"))
        fx(search.event.key.down @= ev("Escape"))
        search.value() shouldBe "dogs"
        fx(search.keys.reset("search.clear"))
        fx(SearchField.keys.rebind("search.clear", Chord("Escape"), Chord("Back")))
        try {
          fx(search.event.key.down @= ev("Back"))
          search.value() shouldBe ""
        } finally fx(SearchField.keys.reset("search.clear"))
      }
    }
  }

  "A field's list of completions" should {
    "light, choose, close and remove by its keys, rebound for every field" in {
      var did = List.empty[String]
      val list = new CompletionList {
        def lightNext(): Unit = did = did :+ "next"
        def lightPrevious(): Unit = did = did :+ "previous"
        def chooseLit(): Unit = did = did :+ "choose"
        def close(): Unit = did = did :+ "close"
        def removeLit: Option[() => Unit] = if (did.contains("choose")) Some(() => did = did :+ "remove") else None
      }
      def run(e: KeyEvent): Boolean = fx(CompletionList.keys.find(e, list).map(f => f()).nonEmpty)
      run(ev("ArrowDown")) shouldBe true
      run(ev("ArrowUp")) shouldBe true
      run(ev("Delete", shift = true)) shouldBe false
      run(ev("Tab")) shouldBe true
      run(ev("Delete", shift = true)) shouldBe true
      run(ev("Escape")) shouldBe true
      // a modifier held: the field's, as before
      run(ev("ArrowDown", shift = true)) shouldBe false
      did shouldBe List("next", "previous", "choose", "remove", "close")
      // Tab alone chooses, every field: Enter submits
      fx(CompletionList.keys.rebind("completion.choose", Chord("Tab")))
      try run(ev("Enter")) shouldBe false finally fx(CompletionList.keys.reset("completion.choose"))
      run(ev("Enter")) shouldBe true
    }
  }

  "A switch, the scale control and an embed" should {
    "flip, scale and leave by their keys" in {
      val sw = fx(new Switch("Wi-Fi"))
      onScreen(sw) {
        fx(sw.focus())
        press("Space") shouldBe true
        sw.on() shouldBe true
        press("Enter") shouldBe true
        sw.on() shouldBe false
        rebinds(Switch.keys, sw.keys, "switch.toggle", () => sw, ev(" "))
      }
      val scale = fx(new ScaleControl("Size"))

      onScreen(scale) {
        try {
          takes(scale, ev("+")) shouldBe true
          takes(scale, ev("=")) shouldBe true
          takes(scale, ev("-")) shouldBe true
          takes(scale, ev("ArrowRight")) shouldBe true
          takes(scale, ev("ArrowUp")) shouldBe false
          rebinds(ScaleControl.keys, scale.keys, "scale.larger", () => scale, ev("ArrowRight"))
        } finally ()
      }
      val embed = fx(new Embed("spec-embed"))
      val target = fx(new Container { focusable @= true; size.width @= 20.0; size.height @= 20.0 })
      onScreen(embed) {
        // with no exit, Escape goes on
        takes(embed, ev("Escape")) shouldBe false
        fx(embed.exit @= Some(target))
        takes(embed, ev("Escape")) shouldBe true
        takes(embed, ev("GoBack")) shouldBe true
        rebinds(Embed.keys, embed.keys, "embed.leave", () => embed, ev("Escape"))
      }
    }
  }

  "The new keys" should {
    "be listed with words in every shipped language" in {
      val ids = List("keys.remove", "keys.back")
      val langs = everyui.i18n.Words.languages
      List("en", "de", "es", "fr", "it", "nl", "pt", "tr", "ar", "zh", "zh_Hant").foreach { code =>
        ids.foreach(id => withClue(code + " " + id + ": ")(langs(code).contains(id) shouldBe true))
      }
      // a slider's commands listed for its shortcuts, labelled
      val s = fx(new Slider(Var(0.0)))
      fx(s.keysListed.map(_.id)) should contain("slider.on")
    }
  }
}
