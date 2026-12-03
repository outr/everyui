package everyui.app

import everyui.component.{Component, Container, TextView}
import everyui.event.{Key, KeyEvent}
import everyui.font.MaterialIcon
import everyui.keymap.{Chord, Keymap}
import everyui.list.VirtualList
import everyui.render.Platform
import everyui.seam.*
import everyui.theme.{Icons, Lighting, Shape, Theme}
import everyui.ui
import reactify.*

/** Every kind of seam (`everyui.seam`) used as an app uses it, its answers logged and checked (`demo=seam`): the probe
  * the Roku and Swift emitters are held to. Each check logs "seam ok <what>" or "seam FAILED <what>", and the last line
  * says how many failed. */
object SeamDemo {
  private var failed = 0

  private def check(what: String, ok: Boolean): Unit = {
    if (!ok) failed += 1
    Platform.log("seam " + (if (ok) "ok " else "FAILED ") + what)
  }

  private def words(text: String): Component = {
    val t = new TextView
    t.content @= text
    t
  }

  private def said(c: Component): String = c match {
    case t: TextView => t.content()
    case box: Container => "[" + box.children().toList.map(said).mkString(",") + "]"
    case _ => "?"
  }

  private def wrapped(mark: String, drawn: Component): Component = {
    val box = new Container
    box.children ++= Vector(words(mark), drawn)
    box
  }

  def run(): Unit = {
    failed = 0
    val owner = new Container
    ui.children += owner

    // Policy and Token
    val app = Var(2)
    val p = owner.own(Policy.follow(app))
    app @= 3
    check("policy follows", p() == 3)
    p @= 5
    app @= 4
    check("policy set", p() == 5)
    p.reset()
    check("policy reset", p() == 4)
    Theme.shape @= Shape(card = Some(10.0))
    check("token", Theme.shape().corner(Theme.shape().card, 12.0) == 10.0 &&
      Theme.shape().corner(Theme.shape().menu, 8.0) == 8.0)
    Theme.shape.reset()
    check("token reset", Theme.shape() == Shape() && Icons.close() == MaterialIcon.Close)

    // Presenter and Registry
    val shown = new Presenter[String, String](s => "own " + s)
    val own = shown.present("a")
    shown @= Some(s => "app " + s)
    check("presenter", own == "own a" && shown.present("b") == "app b")
    val registry = new Registry[Int](List("a" -> 1))
    val undo = registry.register("a")(2)
    val replaced = registry("a").contains(2)
    undo()
    check("registry", replaced && registry("a").contains(1) && registry("b").isEmpty)

    // Part, Slot, Stack
    val part = new Part[String](s => words(s))
    val mine = part.derive(owner)
    part.decorate("a")((_, d) => wrapped("a", d))
    mine.decorate("m")((_, d) => wrapped("m", d))
    check("part", said(mine("x")) == "[m,[a,x]]")
    mine.render @= (s => words(s + "!"))
    check("part render", said(mine("x")) == "[m,[a,x!]]" && said(part("x")) == "[a,x]")
    val slot = Slot.follow(Slot.empty[String])
    val empty = slot.view("x").isEmpty
    slot @= (s => Some(words("in " + s)))
    check("slot", empty && slot.view("x").map(said).contains("in x"))
    val stack = new Stack[String](List(StackItem("one", s => Some(words("1" + s))),
      StackItem("two", s => Some(words("2" + s)))))
    stack.add(StackItem("half", s => Some(words("h" + s))), before = "two")
    stack.remove("one")
    check("stack", stack.views("x").map(said) == List("hx", "2x"))

    // Actions
    var ran = ""
    val actions =
      new Actions[String](List(ActionProvider("copy", s => List(Action.now("copy", "Copy")(() => ran = s)))))
    actions.add(ActionProvider("share", _ => List(Action.now("share", "Share")(() => ()))), before = "copy")
    actions("z").find(_.id == "copy").foreach(_.perform())
    check("actions", actions("z").map(_.id) == List("share", "copy") && ran == "z" &&
      actions.menu("z").map(i => if (i.separator) "-" else i.label) == List("Share", "-", "Copy"))

    // Keys, and a key dispatched to a component's keys and to a layer
    var did = ""
    val flips =
      Keys[String](new KeyCommand[String]("probe.flip", () => "Flip", List(Chord("F")), s => Some(() => did = s)))
    val instance = flips.derive()
    val f = KeyEvent(Key.Other, "f")
    instance.find(f, "a").foreach(run => run())
    val found = did == "a"
    instance.rebind("probe.flip", Chord("R"))
    check("keys", found && instance.find(f, "b").isEmpty && flips.find(f, "c").nonEmpty)
    instance.unbind("probe.flip")
    check("keys unbind", instance.find(KeyEvent(Key.Other, "r"), "d").isEmpty)
    val board = new Container {
      focusable @= true
      size.width @= 40.0
      size.height @= 40.0
      override def keysFor(e: KeyEvent): Option[() => Unit] = flips.find(e, "board")
    }
    owner.children += board
    board.focus()
    did = ""
    everyui.focus.Focus.key("F", true)
    everyui.focus.Focus.key("F", false)
    check("keys dispatched", did == "board")
    var layered = false
    val layer = new Keymap
    layer.add("probe.layer", "Layer", Chord("F")) { layered = true }
    val off = Keymap.layer(layer)
    everyui.focus.Focus.key("F", true)
    everyui.focus.Focus.key("F", false)
    off()
    check("keymap layer", layered)

    // Signal
    val opened = new Signal[String]
    var heard: List[String] = Nil
    var handled: List[String] = Nil
    opened.attach(s => heard = heard :+ s)
    opened.emit("a")(s => handled = handled :+ s)
    opened.intercept @= Some(s => if (s == "b") Handled.Yes else Handled.No)
    val taken = opened.emit("b")(s => handled = handled :+ s)
    check("signal", taken == Handled.Yes && handled == List("a") && heard == List("a", "b"))

    // the lighting Policy, as a list follows it
    val list = VirtualList.text[String](Var(Vector("a", "b")), s => s, s => s)
    owner.children += list
    val follows = list.lighting() == Lighting.keys
    Theme.lighting @= Lighting.focus
    val reached = list.lighting() == Lighting.focus
    Theme.lighting.reset()
    check("lighting", follows && reached && Lighting.keys.lit(true, true) && !Lighting.keys.lit(true, false) &&
      Lighting.focus.lit(true, false))

    // the focus look, the controls' lighting, the first arrow, the presentation and the hand-offs, as an app sets them
    val tile = new Container {
      focusable @= true
      size.width @= 40.0
      size.height @= 40.0
    }
    owner.children += tile
    everyui.focus.Focus.decorate(tile)
    val save = new everyui.component.Button("Save")
    owner.children += save
    val navy = everyui.Color.fromHex("1a2a4f")
    Theme.focusLook @= everyui.theme.FocusLook(ring = Some(everyui.Color.fromHex("00e5ff")), fill = Some(navy))
    Theme.lighting @= Lighting.focus
    tile.focus()
    val decorated = tile.backgroundColor() == navy && tile.borderWidth() == 2.5
    save.focus()
    check("focus look", decorated && save.backgroundColor() == navy && tile.borderWidth() == 0.0 &&
      everyui.theme.FocusLook.fillOf(Theme.control()) == navy)
    Theme.focusLook.reset()
    Theme.lighting.reset()
    check("focus look reset", everyui.theme.FocusLook.fillOf(Theme.control()) == Theme.control() &&
      Lighting.keys.litOn(save) == save.focusShown())
    // NaboTV's tile: glowing, grown and ringed over what it holds (never grown on a Roku, which blurs what it scales)
    val glow = everyui.Shadow(0.0, 0.0, 16.0, everyui.Color.fromHex("00e5ff").withAlpha(0.45))
    Theme.focusLook @= everyui.theme.FocusLook(glow = Some(glow))
    Theme.lighting @= Lighting.focus
    val card = new Container {
      focusable @= true
      size.width @= 40.0
      size.height @= 60.0
    }
    card.children += words("Poster")
    owner.children += card
    everyui.focus.Focus.decorate(card, over = true, grow = Some(1.15))
    card.children += words("Title")
    card.focus()
    val grown = if (Platform.kind == everyui.PlatformKind.Roku) 1.0 else 1.15
    val glowing = card.shadow() == Some(glow) && card.scale() == grown && card.children().last.borderWidth() == 2.5
    save.focus()
    check("focus look glow and grow", glowing && card.shadow().isEmpty && card.scale() == 1.0 &&
      save.shadow().isEmpty)
    Theme.focusLook.reset()
    Theme.lighting.reset()
    // a ring set off from what it rings, on EveryUI's own kinds: outside the button, its edge at rest
    Theme.focusLook @= everyui.theme.FocusLook(ringWidth = Some(3.0), ringOffset = Some(2.0))
    Theme.lighting @= Lighting.focus
    val ok = new everyui.component.Button("OK")
    owner.children += ok
    ok.focus()
    val outer = ok.children().collect { case r: Container if r.position.left() == -5.0 => r }
    check("focus look ring offset", outer.size == 1 && outer.head.borderWidth() == 3.0 && ok.borderWidth() == 0.0)
    Theme.focusLook.reset()
    Theme.lighting.reset()
    val menuFirst = everyui.menu.Menu.defaults.firstArrow()
    everyui.picker.FilterPicker.defaults.firstArrow @= everyui.focus.FirstArrow.Lights
    val pickerFirst = everyui.picker.FilterPicker.defaults.firstArrow()
    everyui.picker.FilterPicker.defaults.firstArrow.reset()
    check("first arrow", menuFirst == everyui.focus.FirstArrow.Lights &&
      pickerFirst == everyui.focus.FirstArrow.Lights &&
      everyui.picker.FilterPicker.defaults.firstArrow() == everyui.focus.FirstArrow.MovesOn)
    val ask = everyui.component.OverlayAsk(everyui.component.OverlayForm.Drop, true, false, 400.0)
    val sheeted = everyui.menu.Menu.defaults.presentation()(ask) == everyui.component.OverlayForm.Sheet
    everyui.date.DateField.defaults.presentation @= (_ => everyui.component.OverlayForm.Full)
    val full = everyui.date.DateField.defaults.presentation()(ask) == everyui.component.OverlayForm.Full
    everyui.date.DateField.defaults.presentation.reset()
    check("presentation", sheeted && full &&
      everyui.date.DateField.defaults.presentation()(ask) == everyui.component.OverlayForm.Centred)
    // a dialog dropped from the button that opened it (`OverlayDrop`): under it, or over it where below has no room
    val opener = new Container {
      size.width @= 60.0
      size.height @= 20.0
    }
    owner.children += opener
    val popover = new everyui.dialog.DialogPanel("Rename", List(words("Words")), Nil)
    popover.presentation @= (_ => everyui.component.OverlayForm.Drop)
    popover.open(anchor = Some(opener))
    val droppedTop = popover.position.top()
    everyui.component.Modal.remove(popover)
    check("presentation anchor", droppedTop == opener.absoluteTop + opener.size.height() + Theme.density().of(4.0) ||
      droppedTop + popover.size.height() <= opener.absoluteTop)
    // a select's choices up as a sheet where the app says so, on the web too (the page's select put by for its words),
    // and the page's select back with EveryUI's own presentation
    val select = new everyui.component.Select(List("Low", "High"))
    select.size.width @= 120.0
    select.size.height @= 36.0
    owner.children += select
    select.presentation @= (_ => everyui.component.OverlayForm.Sheet)
    select.event.click @= everyui.event.PointerEvent(everyui.event.PointerKind.Click, 0.0, 0.0)
    val listedUp = everyui.component.Modal.top.exists(_.kind == "Menu")
    while (everyui.component.Modal.showing) everyui.component.Modal.close()
    val wordsShown: () => Boolean = () => select.children().exists {
      case t: TextView => t.content() == "Low"
      case _ => false
    }
    val listedWords = wordsShown()
    select.presentation.reset()
    check("select presentation", listedUp && listedWords &&
      wordsShown() != everyui.PlatformKinds.browser(Platform.kind))
    val rail = new Container
    owner.children += rail
    rail.focusSuccessor @= everyui.focus.FocusSuccessor.first
    rail.returnFocus @= everyui.focus.ReturnFocus(_ => Some(save))
    check("hand-offs", !(rail.focusSuccessor() eq everyui.focus.FocusSuccessor.nearest) &&
      rail.returnFocus().to(None).exists(_ eq save) &&
      (Container.defaults.focusSuccessor() eq everyui.focus.FocusSuccessor.nearest))
    var rested = 0
    val resting = everyui.focus.Focus.settled.attach(_ => rested += 1)
    everyui.focus.Focus.settled.emit(save)(_ => ())
    everyui.focus.Focus.settled.reactions -= resting
    check("settled", rested == 1)
    // the kinds' keys, as an app rebinds, unbinds and adds to them
    def press(name: String): Unit = {
      everyui.focus.Focus.key(name, true)
      everyui.focus.Focus.key(name, false)
    }
    // a keymap's command runs once a press, not on its release nor for a double-tap of nothing (the Roku ran every
    // command on every key while `&&` read its right side first)
    var globals = 0
    Keymap.global.add(new everyui.keymap.Command("probe.count", "Count", List(Chord("Y")), () => globals += 1))
    press("y")
    Keymap.global.remove("probe.count")
    check("keymap once a press", globals == 1)
    list.size.width @= 200.0
    list.size.height @= 100.0
    list.focus()
    press("ArrowDown")
    val moved = list.current().contains("b")
    VirtualList.keys.rebind("list.up", Chord("K"))
    press("ArrowUp")
    val passed = list.current().contains("b")
    list.focus()
    press("k")
    val rebound = list.current().contains("a")
    VirtualList.keys.reset("list.up")
    check("kind keys", moved && passed && rebound)
    list.keys.unbind("list.down")
    val unbound = list.keysFor(KeyEvent(Key.ArrowDown, "ArrowDown")).isEmpty
    list.keys.reset("list.down")
    var legacy = ""
    list.keys = (e: KeyEvent) => if (e.name == "q") Some(() => legacy = "q") else None
    press("q")
    check("kind keys unbound and legacy", unbound && legacy == "q" &&
      Keymap.listed.exists(_.id == "list.down") && !Keymap.listed.exists(_.id == "legacy"))
    val tabs = new everyui.kit.TabBar(Var("a"), 300.0, showOnFocus = false)
    List("a", "b", "c").foreach(k => tabs.add(k, k))
    owner.children += tabs
    tabs("a").foreach(_.focus())
    press("End")
    val ended = tabs("c").exists(_.focused())
    tabs.keys.unbind("tabs.first")
    press("Home")
    check("tab keys", ended && tabs("c").exists(_.focused()) && Keys.any(List(Chord.any), KeyEvent(Key.Home, "Home")) &&
      everyui.event.Keys.of("Home") == Key.Home && everyui.event.Keys.of("F2") == Key.F2 &&
      everyui.event.Keys.of("F13") == Key.Other)
    var hooked = ""
    val unhook = everyui.focus.Focus.onKeyEvent(e => {
      hooked = e.name + (if (e.shift) "+" else "")
      e.name == "F7"
    })
    press("F7")
    unhook()
    val dialog = new Container
    dialog.focusable @= true
    dialog.size.width @= 20.0
    dialog.size.height @= 20.0
    everyui.component.Modal.over(dialog, dialog)
    var dialogs = 0
    everyui.component.Modal.keymap(dialog).foreach(_.add(new everyui.keymap.Command("probe.dialog", "Dialog",
      List(Chord("G")), () => dialogs += 1)))
    val dialogLayer = Keymap.layers().size == 1
    press("g")
    everyui.component.Modal.remove(dialog)
    check("hooks", hooked == "F7")
    check("dialog keymap", dialogLayer && dialogs == 1 && Keymap.layers().isEmpty)
    // the chat's and Markdown's seams, as an app uses them
    ChatSeamProbe.run(owner, (what, ok) => check(what, ok))
    // Phase 2: the rest of the kinds' keys, a screen's Back and focus travel
    RestSeamProbe.run(owner, (what, ok) => check(what, ok))

    ui.children -= owner
    owner.dispose()
    Platform.log("seam done: " + failed.toString + " failed")
  }
}
