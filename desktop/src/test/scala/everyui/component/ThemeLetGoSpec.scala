package everyui.component

import everyui.chat.{ActivityLead, ActivityStatus, ActivityView, ChatEntry, ChatReaction, Composer, MessageCtx,
  MessageMarkdown, MessageView, Participant, Transcript, Working, WorkingView}
import everyui.dialog.{DialogAction, DialogPanel}
import everyui.focus.Focus
import everyui.font.MaterialIcon
import everyui.kit.TabGroups
import everyui.memory.ThemeReactions
import everyui.rich.{FormatBar, RichDoc, RichPos, RichRange, RichTextEditor}
import everyui.seam.Stack
import everyui.theme.Theme
import everyui.{FxSpec, ui}
import reactify.*

/** Each view made, shown, changed as it is in use and taken apart leaves nothing bound to the theme's or the language's
  * values (`ThemeReactions`): a view of its own made and never placed, held aside while another stood in its place, or
  * swapped out and dropped, still bound to the theme, held itself and everything it reached for as long as the app ran.
  * A person's own message kept its whole MessageView so, by a name made for it and never shown, until a web tab open
  * for days reached 3 GB. Each case is run once first, for what is made once for every view of its kind (a kind's
  * defaults following the theme), and then measured: the reactions held once it is taken apart are to be no more than
  * before it was made. A view bound to the theme and never placed fails it, which the first case checks of the check
  * itself.
  *
  * A case is a row of `cases`: its name, how it is made, and what is done to it while it shows. */
class ThemeLetGoSpec extends FxSpec {
  private val ada = Participant("u-ada", "Ada")
  private val coder = Participant("agent-coder", "Coder")
  private val words = "Here is the fix, with a spec:\n\n- one\n- two\n\n```scala\nval x = 1\n```\n"

  private def message(self: Boolean, under: Stack[MessageCtx] = MessageView.under): Component = {
    val m = ChatEntry.message(if (self) "own" else "other", if (self) ada else coder, self, words,
      Some(1790000000000L), meta = Some("edited"))
    new MessageView(m, true, 600.0, Var(1790000060000L), MessageMarkdown.render, under = under)
  }

  // why reactions cannot be added, as a transcript hands it its messages (`Transcript.reactionsUnavailable`)
  private val refusal: Var[Option[String]] = Var(None)
  private def reacting(): Component = {
    refusal @= None
    val m = ChatEntry.message("other", coder, false, words, Some(1790000000000L))
    m.reactions @= List(ChatReaction("🎉", 2, mine = true, who = List("Ada", "Coder")),
      ChatReaction("👀", 1, mine = false))
    new MessageView(m, true, 600.0, Var(1790000060000L), MessageMarkdown.render, reacting = true,
      unavailable = refusal())
  }
  private def refused(c: Component): Unit = List(Some("Not in this conversation"), None, Some("Not now"), None)
    .foreach(r => fx(refusal @= r))

  // a transcript with somebody at work, whose detail comes, changes, is opened and goes
  private def working(): Component = {
    val t = new Transcript(Var(Vector[ChatEntry](ChatEntry.message("m0", ada, self = true, "Fix the build",
      Some(1790000000000L)))))
    t.dayMarkers @= false
    t.size.width @= 700.0
    t.size.height @= 400.0
    t.working @= Vector(Working("w", coder, "thinking", 1790000000000L))
    t
  }
  private def detailed(c: Component): Unit = c match {
    case t: Transcript =>
      val long = (1 to 12).map(i => "Step " + i.toString).mkString("\n")
      List(Some("Reading"), Some(long), Some(long + "\nStep 13"), None, Some("Again")).foreach { d =>
        fx(t.working @= Vector(Working("w", coder, "thinking", 1790000000000L, detail = d)))
        settle()
        fx(t.list.refresh())
        // its Show more opened once there is something to open
        fx(found(t).flatMap(_.detailMore).filter(_.visible()).foreach(_.press()))
      }
    case _ => ()
  }
  private def found(c: Component): List[WorkingView] = c match {
    case w: WorkingView => List(w)
    case k: Container => k.children().toList.flatMap(found)
    case _ => Nil
  }

  private def activity(lead: ActivityLead, id: String = "call", time: Long = 1790000000000L): ChatEntry.Activity = {
    val a = ChatEntry.activity(id, "Ran the test suite", ActivityStatus.Succeeded,
      Some(ChatEntry.textDetails("sbt test", "[info] 412 tests passed")), Some(time))
    a.lead @= lead
    a
  }

  // the activity each ActivityView case was made for, to change its lead as it shows
  private var call: Option[ChatEntry.Activity] = None
  private def calling(lead: ActivityLead): Component = {
    val a = activity(lead)
    call = Some(a)
    new ActivityView(a, 600.0, () => None)
  }
  private def lead(to: ActivityLead*): Unit = to.foreach(l => fx(call.foreach(_.lead @= l)))

  private def transcript(): Component = {
    // the person's own and an agent's in turn, every fifth a call led by the agent's face and opened
    val entries: Vector[ChatEntry] = (0 until 40).toVector.map { i =>
      val time = 1790000000000L + i * 60000L
      if (i % 5 == 4) {
        val a = activity(ActivityLead.Person(coder), "call" + i.toString, time)
        a.expanded @= true
        a
      }
      else ChatEntry.message("m" + i.toString, if (i % 2 == 0) ada else coder, self = i % 2 == 0,
        "Message " + i.toString + " of the conversation.", Some(time))
    }
    val t = new Transcript(Var(entries))
    t.dayMarkers @= false
    t.evictAfter @= Some(scala.concurrent.duration.Duration.Zero)
    t.size.width @= 700.0
    t.size.height @= 400.0
    t
  }
  // scrolled from the end to the top and back, so rows are made again for other entries and what each kept let go
  private def scrolled(c: Component): Unit = c match {
    case t: Transcript =>
      List(0.0, t.list.total / 2.0, t.list.total, 0.0, t.list.total).foreach { to =>
        fx(t.list.scrollTop(to))
        (1 to 5).foreach(_ => fx(t.list.refresh()))
      }
    case _ => ()
  }

  private def tabs(): Component = {
    val g = new TabGroups[String](k => k, k => new TextView { content @= "The tab " + k }, k => k)
    g.size.width @= 400.0
    g.size.height @= 200.0
    g.open("a", focus = false)
    g
  }
  private def dirtied(c: Component): Unit = c match {
    case g: TabGroups[?] =>
      val t = g.asInstanceOf[TabGroups[String]]
      List(true, false, true, true).foreach(on => fx(t.dirty("a", on)))
    case _ => ()
  }

  private def richComposer(): Component = {
    val k = new Composer(_ => (), touch = false)
    k.rich @= true
    k
  }
  // written in, the toolbar shown and hidden, words chosen under the floating toolbar and the choice let go
  private def formatted(c: Component): Unit = c match {
    case k: Composer =>
      fx {
        k.text @= "Hello **there**"
        k.formatting @= true
      }
      fx(k.formatting @= false)
      fx {
        k.input.stop.focus()
        k.richField.editor.select(RichRange(RichPos(0, 0), RichPos(0, 5)))
      }
      Thread.sleep(50L)
      fx(k.richField.editor.select(RichRange.at(RichPos(0, 0))))
      Thread.sleep(400L)
      fx(k.rich @= false)
    case _ => ()
  }
  // a format bar beside the editor it formats, its buttons pressed over a mixed choice
  private def formatBar(): Component = {
    val box = new Container
    val editor = new RichTextEditor(RichDoc.empty, 300.0, 60.0, 120.0)
    box.children += editor
    box.children += new FormatBar(editor, () => ())
    box
  }
  // bold, a quote and bold again over words partly bold already
  private def barPressed(c: Component): Unit = c match {
    case box: Container =>
      val editor = box.children().collectFirst { case e: RichTextEditor => e }
      val bar = box.children().collectFirst { case b: FormatBar => b }
      editor.foreach { e =>
        fx {
          e.setTyped("one **two** three")
          e.select(RichRange(RichPos(0, 0), RichPos(0, 7)))
        }
      }
      bar.foreach(b => List(0, 7, 0).foreach(i => fx(b.buttons(i).activate())))
    case _ => ()
  }

  // a view bound to the theme, made by its container and never placed, as MessageView's name was
  private class Unplaced(owned: Boolean) extends Container {
    private val name: TextView = new TextView {
      content @= "Ada"
      color := Theme.text()
    }
    if (owned) ownView(name)
    /** The view, to take apart at the end: left, it would be held by the theme for the rest of the run. */
    def left: TextView = name
  }

  private val nothing: Component => Unit = _ => ()

  /** The cases: a name, how it is made, and what is done to it while it shows. */
  private val cases: List[(String, () => Component, Component => Unit)] = List(
    ("A container's view made and never placed, disposed with it (ownView)", () => new Unplaced(true), nothing),
    ("A MessageView of the person's own", () => message(self = true), nothing),
    ("A MessageView of somebody else's", () => message(self = false), nothing),
    ("A MessageView of the person's own, its transcript without the meta line", () => message(self = true,
      new Stack(List(MessageView.attentionItem, MessageView.repliesItem, MessageView.actionsItem))), nothing),
    ("A MessageView of somebody else's, without reactions or the meta line", () => message(self = false,
      new Stack(List(MessageView.attentionItem, MessageView.repliesItem, MessageView.actionsItem))), nothing),
    ("An ActivityView with no lead", () => calling(ActivityLead.None), nothing),
    ("An ActivityView led by a face", () => calling(ActivityLead.Person(coder)), nothing),
    ("An ActivityView led by a face, the lead taken away", () => calling(ActivityLead.Person(coder)),
      (_: Component) => lead(ActivityLead.None)),
    ("An ActivityView with no lead, a lead come and gone and come again",
      () => calling(ActivityLead.None),
      (_: Component) => lead(ActivityLead.Person(coder), ActivityLead.None,
        ActivityLead.Icon(MaterialIcon.Description))),
    ("A Transcript of own and others' messages and led calls, scrolled through and its rows let go",
      () => transcript(), scrolled),
    ("A MessageView with reactions, turned off with a reason and on again", () => reacting(), refused),
    ("A Transcript with somebody at work, the detail come, changed, opened and gone", () => working(), detailed),
    ("A Composer, written in", () => new Composer(_ => (), touch = false),
      (c: Component) => c match {
        case k: Composer => fx(k.text @= "Hello there")
        case _ => ()
      }),
    ("A Composer, rich, written in, its toolbar shown and hidden, words chosen under the floating toolbar",
      () => richComposer(), formatted),
    ("A FormatBar beside its editor, pressed over words partly bold", () => formatBar(), barPressed),
    ("A DialogPanel with no title", () => new DialogPanel("", List(new TextView { content @= "Words" }),
      List(DialogAction("OK", () => (), default = true))), nothing),
    ("TabGroups, a tab marked unsaved and not, again and again", () => tabs(), dirtied)
  )

  private def settle(): Unit = (1 to 4).foreach { _ =>
    fx(())
    Thread.sleep(20L)
  }

  // made, shown, changed and taken apart
  private def cycle(make: () => Component, change: Component => Unit): Component = {
    val c = fx {
      val made = make()
      ui.children += made
      made
    }
    settle()
    change(c)
    settle()
    fx {
      ui.children -= c
      c.dispose()
    }
    settle()
    c
  }

  private def held(): Int = fx(ThemeReactions.count())

  // where the counts differ, by value
  private def differs(was: List[(String, Int)], now: List[(String, Int)]): String =
    now.zip(was).filter(p => p._1._2 != p._2._2).map(p => p._1._1 + " " + p._2._2.toString + " -> " +
      p._1._2.toString).mkString(", ")

  "A view taken apart" should {
    "fail the check where it made a view bound to the theme and never placed it" in {
      val first = cycle(() => new Unplaced(false), nothing).asInstanceOf[Unplaced]
      val before = held()
      val second = cycle(() => new Unplaced(false), nothing).asInstanceOf[Unplaced]
      try held() should be > before
      finally fx {
        first.left.dispose()
        second.left.dispose()
      }
    }

    cases.foreach { c =>
      (c._1 + ": leave nothing bound to the theme") in {
        try {
          cycle(c._2, c._3)
          val before = held()
          val was = fx(ThemeReactions.each())
          cycle(c._2, c._3)
          // (what lets go a turn or two later given its turns, what never does failing after the wait; fewer is what
          // an earlier spec left going meanwhile)
          val back = eventually(ThemeReactions.count() <= before)
          if (!back) info("held after it was taken apart: " + differs(was, fx(ThemeReactions.each())))
          back shouldBe true
        } finally fx {
          ui.children.clear()
          Focus.focused @= None
          call = None
        }
      }
    }
  }
}
