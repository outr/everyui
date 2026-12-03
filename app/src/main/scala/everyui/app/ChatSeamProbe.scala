package everyui.app

import everyui.Color
import everyui.chat.*
import everyui.component.{Component, Container, TextView}
import everyui.kit.Highlight
import everyui.markdown.{BlockAction, Markdown, MarkdownView}
import everyui.seam.*
import everyui.text.{TextArea, TextRun}
import everyui.theme.Theme
import reactify.*

/** The chat's and Markdown's seams used as an app uses them, for `demo=seam` (`SeamDemo`): a message's parts and the
  * places under its bubble, its tone and its actions, an entry's lifecycle, a composer's chips, menus and queue, a
  * block's actions, a fence and a language of the app's, and the code face. Each check is `check`'s. */
object ChatSeamProbe {
  private def words(text: String): Component = {
    val t = new TextView
    t.content @= text
    t
  }

  // every word under `c`, in order
  private def said(c: Component): List[String] = c match {
    case t: TextView => List(t.content())
    case box: Container => box.children().toList.flatMap(said)
    case _ => Nil
  }

  def run(owner: Container, check: (String, Boolean) => Unit): Unit = {
    val ada = Participant("u-ada", "Ada")
    val m = ChatEntry.message("m1", ada, self = false, "Hello")
    val ctx = new MessageCtx(m, true, None, () => 400.0)

    // a message's part, replaced for one owner, EveryUI's decorators still run
    val part = Transcript.parts.message.derive(owner)
    part.render @= (c => words("drawn " + c.entry.id))
    check("chat part", said(part(ctx)) == List("drawn m1") && part.all.map(_.id) == List("rail", "highlights"))

    // a place of the app's under a bubble
    val under = MessageView.under.derive(owner)
    under.add(StackItem("waiting", (c: MessageCtx) => Some(words("waiting " + c.entry.id))), before = "meta")
    val view = new MessageView(m, true, 400.0, Var(0L), (text, _) => words(text()), under = under)
    owner.children += view
    check("chat under", said(view).contains("waiting m1") &&
      under.items().map(_.id) == List("attention", "replies", "reactions", "waiting", "meta", "actions"))

    // a bubble's tone and the buttons beside it
    val red = Color.fromHex("#e5484d")
    val tone = owner.own(Policy.follow(Transcript.bubbleTone))
    val own = tone()(m).fill == MessageView.fill(false)
    tone @= (_ => BubbleTone(red))
    check("chat tone", own && tone()(m) == BubbleTone(red))
    val undo = Transcript.messageActions.add(ActionProvider("quote", (c: MessageCtx) =>
      c.message.toList.map(x => Action.now("quote", "Quote")(() => ()))))
    val ids = Transcript.messageActions(ctx).map(_.id)
    undo()
    check("chat actions", ids.contains("quote") &&
      Transcript.messageActions.providers().map(_.id) == List("copy", "react", "menu.copy", "menu.author"))

    // an entry's lifecycle
    val life = EntryLifecycle(evictable = e => e.id != "typed", version = e => e)
    check("chat lifecycle", Transcript.entryLifecycle().version == EntryLifecycle.once &&
      !life.evictable(ChatEntry.custom("typed", () => new Container)) && life.version(m) == m)

    // a composer's chips, menus and queue
    val composer = new Composer(_ => (), touch = false)
    owner.children += composer
    composer.chips.add(StackItem("model", (_: Composer) => Some(words("Opus"))), before = "files")
    composer.plusItems @= List(ComposerItem("Import"), ComposerItem.separator, ComposerItem("Poll"))
    composer.queueActions @= List(QueueAction("Stop tools", () => ()))
    val queued = new QueuedCtx(Draft("A", Nil), None, composer)
    val held = new QueuedCtx(Draft("B", Nil), Some(HeldDraft("h1", Draft("B", Nil))), composer)
    check("composer chips", composer.chipsShown() && composer.chips.items().map(_.id) == List("model", "files", "app"))
    val entries = composer.plusEntries.map(i => if (i.separator) "-" else i.label)
    check("composer actions", entries.drop(entries.length - 3) ==
      List("Import", "-", "Poll") && composer.pausedActions(composer).map(_.id) ==
      List("queue.sendNext", "queue.clear", "Stop tools") &&
      composer.draftActions(queued).map(_.id) == List("queue.edit", "queue.remove") && composer.draftActions(held).isEmpty)

    // a block's actions, as Actions and as the older functions
    Markdown.blockActions.remove("copy.quote")
    val removed = MarkdownView.blockActions.get == List(BlockAction.copyCode)
    Markdown.blockActions.providers.reset()
    check("markdown actions", removed && MarkdownView.blockActions.get == BlockAction.defaults &&
      Markdown.blockActions.providers().map(_.id) == List("copy.code", "copy.quote"))

    // a fence and a language of the app's, and the code face
    val unfence = Markdown.blocks.register("probe")(f => words("fence " + f.code()))
    val md = MarkdownView("```probe\nx\n```", 300.0)
    owner.children += md
    check("markdown fence", said(md).contains("fence x"))
    unfence()
    val uncolour = Highlight.languages.register("probe")(c => List(TextRun(c, color = "#ff0000")))
    val coloured = Highlight.runs("y", "probe") == List(TextRun("y", color = "#ff0000"))
    uncolour()
    check("highlight language", coloured && Highlight.languages("probe").isEmpty && Highlight.languages("diff").nonEmpty)
    Theme.monoFamily @= "Probe Mono"
    val face = TextArea.codeFace
    Theme.monoFamily.reset()
    check("mono family", face == "Probe Mono" && TextArea.codeFace == "Roboto Mono")
  }
}
