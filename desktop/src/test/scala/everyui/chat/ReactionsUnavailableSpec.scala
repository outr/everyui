package everyui.chat

import everyui.component.{Component, Container, IconButton, Modal, TextView}
import everyui.emoji.{EmojiPicker, EmojiWords}
import everyui.event.{Pointer, PointerEvent, PointerKind}
import everyui.focus.Focus
import everyui.font.MaterialIcon
import everyui.kit.{Toast, ToastRequest}
import everyui.{FxSpec, ui}
import reactify.*

/** Reactions turned off with a reason (`Transcript.reactionsUnavailable`): the "+" under a message and Add reaction
  * beside it stay where they are, drawn out of use and saying "Add reaction: <reason>" in their tooltips and to a screen
  * reader; Add reaction as a menu's entry is disabled with the reason under it; a press on either, or on a reaction
  * already there (which still shows), shows the reason as a toast and is not heard on `onReact`; and the reason
  * changing is followed where everything is, no row or button made again. With reactions off it shows nothing, as
  * before. */
class ReactionsUnavailableSpec extends FxSpec {
  private val ada = Participant("u-ada", "Ada")
  private val why = "Reactions are not kept in an encrypted conversation yet"
  private def refusedWords: String = EmojiWords.addReaction + ": " + why

  private def onScreen[T](c: Component)(test: => T): T = {
    fx {
      ui.children.clear()
      ui.children += c
    }
    try test finally fx {
      while (Modal.showing) Modal.close()
      ui.children.clear()
      c.dispose()
      Focus.focused @= None
    }
  }

  private def made(enabled: Boolean = true, reason: Option[String] = Some(why)): (ChatEntry.Message, Transcript) = fx {
    val m = ChatEntry.message("m1", ada, self = false, "Shipped the release")
    m.reactions @= List(ChatReaction("🎉", 3, mine = true, who = List("Ada", "Grace", "Me")),
      ChatReaction("👀", 1, mine = false))
    val t = new Transcript(Var(Vector[ChatEntry](m)))
    t.size.width @= 700.0
    t.size.height @= 500.0
    t.reactionsEnabled @= enabled
    t.reactionsUnavailable @= reason
    (m, t)
  }

  private def settle(t: Transcript): Unit = (1 to 5).foreach(_ => fx(t.list.refresh()))
  // (on the FX thread already)
  private def view(t: Transcript): MessageView = t.list.rowAt(t.list.indexOf("m1")).get.asInstanceOf[ChatRow].message.get
  private def all(c: Component): Vector[Component] = c +: c.childComponents.toVector.flatMap(all)
  // the pills under the bubble, the "+" last
  private def pills(t: Transcript): Vector[Container] = fx {
    all(view(t)).collect {
      case c: Container if c.semantics().role == "button" && c.size.height() == MessageView.pillHeight => c
    }
  }
  private def words(c: Component): Vector[String] = fx(all(c).collect { case t: TextView => t.content() })

  private def click(c: Component): Unit = fx(c.event.click @= PointerEvent(PointerKind.Click, 0.0, 0.0))

  // the buttons beside the message, brought by the pointer resting on it
  private def hover(t: Transcript): Unit = {
    fx {
      Pointer.consumed = None
      val i = t.list.indexOf("m1")
      t.list.event.pointer.heard(t.list.event.pointer.move, PointerKind.Move, t.list.absoluteLeft + 60.0,
        t.list.absoluteTop + t.list.top(i) - t.list.offset() + 20.0)
    }
    settle(t)
  }
  private def reactButton(t: Transcript): Option[IconButton] =
    fx(t.actions.flatMap(_.actionButtons.find(_.icon.icon() == MaterialIcon.AddReaction)))

  // what the toasts said while `test` ran, through the app's presenter (nothing drawn)
  private def toasts[T](test: (() => List[String]) => T): T = {
    var asked: List[String] = Nil
    fx(Toast.presenter @= Some((r: ToastRequest) => asked = asked :+ r.words))
    try test(() => asked) finally fx(Toast.presenter @= None)
  }

  "Reactions turned off with a reason" should {
    "keep the + and Add reaction in place, drawn out of use and saying why, the reactions still shown" in {
      val (_, t) = made()
      onScreen(t) {
        settle(t)
        val shown = pills(t)
        // the two reactions and the "+", as they were
        shown.size shouldBe 3
        words(shown(0)) shouldBe Vector("🎉", "3")
        fx(shown(0).tooltip()) shouldBe "Ada, Grace, Me"
        fx(shown(0).opacity()) shouldBe 1.0
        val plus = shown(2)
        fx(plus.tooltip()) shouldBe refusedWords
        fx(plus.semantics().label) shouldBe refusedWords
        fx(plus.opacity()) should be < 1.0
        fx(plus.disabled()) shouldBe true
        // beside the message
        hover(t)
        val b = reactButton(t)
        b.nonEmpty shouldBe true
        fx(b.get.tooltip()) shouldBe refusedWords
        fx(b.get.semantics().label) shouldBe refusedWords
        fx(b.get.opacity()) should be < 1.0
        fx(b.get.disabled()) shouldBe true
        // the other buttons as they were
        fx(t.actions.get.actionButtons.filterNot(x => b.exists(_ eq x)).forall(_.opacity() == 1.0)) shouldBe true
      }
    }
    "make Add reaction a disabled entry of a menu, the reason under it" in {
      val (m, t) = made()
      onScreen(t) {
        val item = fx(t.reactionItem(m))
        item.map(_.label) shouldBe Some(EmojiWords.addReaction)
        item.map(_.enabled) shouldBe Some(false)
        item.map(_.choosable) shouldBe Some(false)
        item.map(_.detail) shouldBe Some(why)
        // in use again: chosen, with nothing under it
        fx(t.reactionsUnavailable @= None)
        val back = fx(t.reactionItem(m))
        back.map(_.enabled) shouldBe Some(true)
        back.map(_.detail) shouldBe Some("")
        // the provider's own action, as an app's menu would take it from the transcript's actions
        fx(t.reactionsUnavailable @= Some(why))
        val acts = fx(t.entryActions(new MessageCtx(m, false, Some(t), () => 600.0)).filter(_.id == "react"))
        acts.map(a => (a.enabled, a.detail)) shouldBe List((false, why))
      }
    }
    "answer a press on the +, on Add reaction and on a reaction with the reason, nothing heard" in toasts { asked =>
      val (m, t) = made()
      var heard: List[Reacted] = Nil
      fx(t.onReact.attach(r => heard = heard :+ r))
      onScreen(t) {
        settle(t)
        click(pills(t).last)
        fx(Modal.showing) shouldBe false
        // a reaction already there: neither the person's taken away nor another's added
        click(pills(t).head)
        click(pills(t)(1))
        // Add reaction beside it, by the pointer and as the keys and a remote press it
        hover(t)
        click(reactButton(t).get)
        val at = fx(t.actions.get.actionButtons.indexWhere(_.icon.icon() == MaterialIcon.AddReaction))
        fx(t.actions.get.run(at))
        // and the picker asked for outright
        fx(t.pickReaction(m, t))
        fx(Modal.showing) shouldBe false
        fx(ui.children().flatMap(c => c.childComponents).collectFirst { case p: EmojiPicker => p }) shouldBe None
        heard shouldBe Nil
        asked() shouldBe List.fill(6)(why)
      }
    }
    "follow the reason as it changes, no row or button made again" in toasts { asked =>
      val (_, t) = made(reason = None)
      var heard: List[Reacted] = Nil
      fx(t.onReact.attach(r => heard = heard :+ r))
      onScreen(t) {
        settle(t)
        hover(t)
        val v = fx(view(t))
        val plus = pills(t).last
        val chip = pills(t).head
        val b = reactButton(t).get
        fx(plus.tooltip()) shouldBe EmojiWords.addReaction
        fx(b.opacity()) shouldBe 1.0
        fx(b.focus())
        // turned off: the same views, out of use
        fx(t.reactionsUnavailable @= Some(why))
        settle(t)
        fx(view(t) eq v) shouldBe true
        fx(pills(t).last eq plus) shouldBe true
        fx(reactButton(t).exists(_ eq b)) shouldBe true
        fx(Focus.focused().exists(_ eq b)) shouldBe true
        fx(plus.tooltip()) shouldBe refusedWords
        fx(plus.opacity()) should be < 1.0
        fx(b.tooltip()) shouldBe refusedWords
        fx(b.opacity()) should be < 1.0
        click(chip)
        heard shouldBe Nil
        asked() shouldBe List(why)
        // another reason, said as it is now
        fx(t.reactionsUnavailable @= Some("Not here"))
        fx(plus.tooltip()) shouldBe EmojiWords.addReaction + ": Not here"
        fx(b.tooltip()) shouldBe EmojiWords.addReaction + ": Not here"
        // and on again: in use where they are
        fx(t.reactionsUnavailable @= None)
        settle(t)
        fx(reactButton(t).exists(_ eq b)) shouldBe true
        fx(plus.tooltip()) shouldBe EmojiWords.addReaction
        fx(plus.opacity()) shouldBe 1.0
        fx(plus.disabled()) shouldBe false
        fx(b.tooltip()) shouldBe EmojiWords.addReaction
        fx(b.opacity()) shouldBe 1.0
        fx(b.disabled()) shouldBe false
        click(chip)
        heard shouldBe List(Reacted("m1", "🎉", on = false))
        click(plus)
        fx(Modal.showing) shouldBe true
      }
    }
    "show nothing with reactions off, whatever the reason" in {
      val (m, t) = made(enabled = false)
      onScreen(t) {
        settle(t)
        pills(t) shouldBe Vector.empty
        fx(t.reactionItem(m)) shouldBe None
        hover(t)
        reactButton(t) shouldBe None
      }
    }
  }
}
