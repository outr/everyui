package everyui.widget

import everyui.{Color, FxSpec, ui}
import everyui.async.Task
import everyui.component.{Button, Component, ScrollContainer, TextView}
import everyui.event.{PointerEvent, PointerKind}
import everyui.focus.Focus
import everyui.font.MaterialIcon
import everyui.i18n.{Direction, Words}
import everyui.kit.SearchField
import everyui.picker.SegmentChip

/** A widget's configure screen on the screen: shown at once and left whatever becomes of what it asks for, a setting's
  * options asked for as it opens, a few of them chips that wrap and more of them rows, what was chosen kept while it is
  * not offered, and the screen opened at what is chosen. */
class WidgetConfigurePageSpec extends FxSpec {
  private val people = Vector(WidgetChoice("ada", "Ada"), WidgetChoice("grace", "Grace"))
  private val chat = WidgetKind("chat", "Chat", "Start a chat", "", Set(WidgetSize.Cell), () => Task.pure(people),
    _.headOption.map(_.key).toSet, _ => Task.pure(WidgetNode.Spacer), privacy = false, single = true)

  private def options(n: Int): Vector[WidgetSettingOption] =
    (1 to n).map(i => WidgetSettingOption("w" + i.toString, "Workspace " + i.toString)).toVector
  private def workspace(ask: () => Task[Vector[WidgetSettingOption]]): WidgetSetting =
    WidgetSetting.asked("workspace", "Workspace", ask)
  private def set(settings: (String, String)*): Option[WidgetSetup] =
    Some(WidgetSetup("chat", Set("grace"), countsOnly = false, settings.toMap))

  private def under(c: Component): Vector[Component] = c +: c.childComponents.flatMap(under)
  private def shown: Vector[Component] = ui.children().flatMap(under)
  private def says(words: String): Boolean = shown.exists {
    case t: TextView => t.content() == words
    case _ => false
  }
  private def rows: Vector[WidgetChoiceRow] = shown.collect { case r: WidgetChoiceRow => r }
  private def chips: Vector[SegmentChip] = shown.collect { case c: SegmentChip => c }
  private def lit: Vector[String] = rows.map(_.semantics()).filter(_.checked.contains(true)).map(_.label)
  private def row(label: String): WidgetChoiceRow = rows.find(_.semantics().label == label).get
  private def button(label: String): Button =
    shown.collect { case b: Button => b }.find(_.label() == label).get
  private def scroll: ScrollContainer = shown.collect { case s: ScrollContainer => s }.head
  private def press(c: Component): Unit = c.event.click @= PointerEvent(PointerKind.Click, 0.0, 0.0)

  /** `check` with the configure screen of `kind` up, handed what it answers as it is left. */
  private def configuring(kind: WidgetKind, setup: Option[WidgetSetup] = None)
                         (check: (() => Option[Option[WidgetSetup]]) => Unit): Unit = {
    var answer: Option[Option[WidgetSetup]] = None
    val ground = fx {
      ui.children.clear()
      Focus.focused @= None
      val was = ui.backgroundColor()
      WidgetConfigure.show(kind, setup, a => answer = Some(a))
      was
    }
    try check(() => fx(answer))
    finally fx {
      val made = ui.children()
      ui.children.clear()
      made.foreach(_.dispose())
      ui.backgroundColor @= ground
      Focus.focused @= None
      Focus.visible @= false
    }
  }

  "A configure screen" should {
    "show at once, say that the choices are loading, and be left with Cancel" in {
      configuring(chat.copy(choices = () => Task.async[Vector[WidgetChoice]](_ => ()))) { answer =>
        fx(says("Chat")) shouldBe true
        fx(says(Words.loading)) shouldBe true
        // nothing to be set to yet
        fx(button(Words.done).enabled()) shouldBe false
        fx(press(button(Words.cancel)))
        answer() shouldBe Some(None)
      }
    }
    "say that the choices could not be loaded, and ask again" in {
      var asked = 0
      val kind = chat.copy(choices = () => {
        asked += 1
        if (asked == 1) throw new IllegalStateException("signed out") else Task.pure(people)
      })
      configuring(kind) { answer =>
        eventually(says(Words("widget.notLoaded"))) shouldBe true
        fx(press(button(Words.retry)))
        eventually(rows.size == 2) shouldBe true
        fx(says(Words("widget.notLoaded"))) shouldBe false
        fx(lit) shouldBe Vector("Ada")
        fx(press(button(Words.done)))
        answer() shouldBe Some(Some(WidgetSetup("chat", Set("ada"), countsOnly = false)))
      }
    }
    "say so of options that never come, and show them where they come after all" in {
      var tell: Vector[WidgetSettingOption] => Unit = _ => ()
      val kind = chat.copy(settings = Vector(workspace(() => Task.async[Vector[WidgetSettingOption]](t => tell = t))))
      val patience = WidgetOffer.patience
      WidgetOffer.patience = 0.01
      try configuring(kind) { _ =>
        eventually(says(Words("widget.notLoaded"))) shouldBe true
        fx(tell(options(3)))
        eventually(chips.size == 3) shouldBe true
        fx(says(Words("widget.notLoaded"))) shouldBe false
      }
      finally WidgetOffer.patience = patience
    }
  }

  "A setting's options" should {
    "be asked for each time the screen opens" in {
      var made = 2
      val kind = chat.copy(settings = Vector(workspace(() => Task.pure(options(made)))))
      configuring(kind)(_ => eventually(chips.size == 2) shouldBe true)
      made = 3
      configuring(kind)(_ => eventually(chips.size == 3) shouldBe true)
    }
    "be chips that wrap within the width where there are a few" in {
      val long = (1 to 6).map(i => WidgetSettingOption(i.toString, "A workspace with a long name " + i.toString)).toVector
      configuring(chat.copy(settings = Vector(WidgetSetting("workspace", "Workspace", long, "1")))) { _ =>
        eventually(chips.size == 6 && chips.map(_.position.top()).distinct.size > 1) shouldBe true
        fx(chips.forall(c => c.position.left() >= 0.0 && c.position.left() + c.size.width() <= 520.0)) shouldBe true
      }
    }
    "start from the right in a right-to-left language" in {
      fx(Direction.rtl @= true)
      try configuring(chat.copy(settings = Vector(workspace(() => Task.pure(options(3)))))) { _ =>
        eventually(chips.size == 3 && chips(0).position.left() > chips(1).position.left()) shouldBe true
        // and the whole of it at the right of a window wider than it
        eventually(chips(0).absoluteLeft > ui.size.width() / 2.0) shouldBe true
      }
      finally fx(Direction.rtl @= false)
    }
    "be rows past six, or with pictures" in {
      configuring(chat.copy(settings = Vector(workspace(() => Task.pure(options(12)))))) { _ =>
        eventually(rows.size == 14) shouldBe true
        fx(chips) shouldBe empty
      }
      val faced = options(2).map(_.copy(picture = Some(WidgetPicture.Disc(MaterialIcon.Star, Color.White))))
      configuring(chat.copy(settings = Vector(workspace(() => Task.pure(faced))))) { _ =>
        eventually(rows.size == 4) shouldBe true
        // its button, its picture and its words
        fx(row("Workspace 1").children().size) shouldBe 3
      }
    }
    "be kept as one is chosen, and none where none was" in {
      val kind = chat.copy(settings = Vector(workspace(() => Task.pure(options(12)))))
      configuring(kind, set()) { answer =>
        eventually(rows.size == 14) shouldBe true
        fx(lit) shouldBe Vector("Grace")
        fx(press(button(Words.done)))
        answer() shouldBe Some(set())
        fx(press(row("Workspace 9")))
        fx(lit) shouldBe Vector("Grace", "Workspace 9")
        fx(press(button(Words.done)))
        answer() shouldBe Some(set("workspace" -> "w9"))
      }
    }
    "leave the one chosen before as it was, no longer offered or not come yet" in {
      configuring(chat.copy(settings = Vector(workspace(() => Task.pure(options(12))))), set("workspace" -> "gone")) {
        answer =>
          eventually(rows.size == 14) shouldBe true
          fx(lit) shouldBe Vector("Grace")
          fx(press(button(Words.done)))
          answer() shouldBe Some(set("workspace" -> "gone"))
      }
      val never = workspace(() => Task.async[Vector[WidgetSettingOption]](_ => ()))
      configuring(chat.copy(settings = Vector(never)), set("workspace" -> "w2")) { answer =>
        eventually(rows.size == 2) shouldBe true
        fx(press(button(Words.done)))
        answer() shouldBe Some(set("workspace" -> "w2"))
      }
    }
  }

  "Many choices" should {
    val names = Vector("Zoë", "Łukasz", "Ágnes", "Omar", "Émile")
    val many = (1 to 60).map(i => WidgetChoice("p" + i.toString, names(i % 5) + " " + i.toString,
      if (i % 2 == 0) "Friends" else "Work")).toVector
    val kind = chat.copy(choices = () => Task.pure(many))
    val far = Some(WidgetSetup("chat", Set("p60"), countsOnly = false))
    def field: Option[SearchField] = shown.collectFirst { case s: SearchField => s }
    def left: Vector[String] = rows.filter(_.visible()).map(_.semantics().label)

    "have a search field over the list, in reach though it opens far down it, and few have none" in {
      configuring(kind, far) { _ =>
        eventually(field.nonEmpty && scroll.offset() > 0.0) shouldBe true
        fx(field.get.absoluteTop) should be >= 0.0
        fx(scroll.absoluteTop) should be >= fx(field.get.absoluteTop + field.get.size.height())
        fx(scroll.absoluteTop + scroll.size.height()) shouldBe fx(ui.size.height()) +- 0.5
        fx(Focus.focused()) shouldBe None
      }
      configuring(chat) { _ =>
        eventually(rows.size == 2) shouldBe true
        fx(field) shouldBe None
        fx(scroll.absoluteTop) shouldBe 0.0
      }
      configuring(chat.copy(searchFrom = 2))(_ => eventually(field.nonEmpty) shouldBe true)
      configuring(kind.copy(searchFrom = Int.MaxValue)) { _ =>
        eventually(rows.size == 60) shouldBe true
        fx(field) shouldBe None
      }
    }
    "be narrowed as it is typed in, from the top, and keep the one chosen though it is not shown" in {
      configuring(kind, far) { answer =>
        eventually(field.nonEmpty && scroll.offset() > 0.0) shouldBe true
        fx(field.get.value @= "ZOE 1")
        fx(left) shouldBe Vector("Zoë 15", "Zoë 10")
        // the rows found close up, one under another
        eventually(math.abs(row("Zoë 10").absoluteTop - row("Zoë 15").absoluteTop) < 200.0) shouldBe true
        fx(scroll.offset()) shouldBe 0.0
        fx(field.get.value @= "friends lukasz")
        fx(left) shouldBe many.filter(c => c.group == "Friends" && c.label.startsWith("Łukasz")).map(_.label)
        def title(group: String): TextView = shown.collectFirst { case t: TextView if t.content() == group => t }.get
        fx((title("Friends").visible(), title("Work").visible())) shouldBe ((true, false))
        fx(press(button(Words.done)))
        answer() shouldBe Some(far)
        fx(press(row(left.head)))
        fx(field.get.value @= "")
        fx(left.size) shouldBe 60
        fx(lit) shouldBe Vector("Łukasz 6")
      }
    }
    "say that nothing was found" in {
      configuring(kind) { _ =>
        eventually(field.nonEmpty) shouldBe true
        def none: TextView = shown.collectFirst { case t: TextView if t.content() == Words.noResults => t }.get
        fx(none.visible()) shouldBe false
        fx(field.get.value @= "nobody")
        fx(left) shouldBe empty
        fx(none.visible()) shouldBe true
      }
    }
  }

  "A long list" should {
    val many = (1 to 80).map(i => WidgetChoice("p" + i.toString, "Person " + i.toString)).toVector
    val kind = chat.copy(choices = () => Task.pure(many))
    val far = Some(WidgetSetup("chat", Set("p60"), countsOnly = false))
    def inView(c: Component): Boolean =
      c.absoluteTop >= 0.0 && c.absoluteTop + c.size.height() <= ui.size.height()

    "open at the one chosen, with nothing focused by it" in {
      configuring(kind, far) { _ =>
        eventually(rows.size == 80 && scroll.offset() > 0.0 && inView(row("Person 60"))) shouldBe true
        fx(Focus.focused()) shouldBe None
      }
    }
    "open at its top where that shows the one chosen" in {
      configuring(kind, Some(WidgetSetup("chat", Set("p2"), countsOnly = false))) { _ =>
        eventually(rows.size == 80) shouldBe true
        // the look at where to open is a turn after the rows are made
        fx(())
        fx(scroll.offset()) shouldBe 0.0
      }
    }
    "have the focus on the one chosen where the keys move it" in {
      fx(Focus.visible @= true)
      configuring(kind, far) { _ =>
        eventually(rows.size == 80 && Focus.focused().exists(_ eq row("Person 60"))) shouldBe true
        fx(inView(row("Person 60"))) shouldBe true
      }
    }
    "open at the setting's where the kind has no choices" in {
      val alone = chat.copy(choices = () => Task.pure(Vector.empty[WidgetChoice]),
        settings = Vector(workspace(() => Task.pure(options(80)))))
      configuring(alone, set("workspace" -> "w60")) { _ =>
        eventually(rows.size == 80 && scroll.offset() > 0.0 && inView(row("Workspace 60"))) shouldBe true
      }
    }
  }
}
