package everyui.app

import everyui.chat.*
import everyui.render.Platform
import everyui.task.Frames
import everyui.theme.{Palette, Theme}
import everyui.ui
import everyui.util.Clock
import reactify.*

/** Marks beside messages' times (`ChatEntry.Message.mark`): one at each stage over a group's first message and at the
  * foot of the rest, one alone on a message with no time, one under words that wrap, and the last message's mark moving
  * on a stage every `step` seconds (1.5), moving until it is read (`still=1` leaves it). `look=rows` or `look=compact` draws them in that look,
  * `times=0` with no times at the foot, `place=under` with the marks under the bubbles, `under=1` with a reaction and
  * answers under two of them, `rtl=1`, `theme=light`. Logs `marks ok`, and `marks read` once the last is read. */
object MarksDemo {
  private val stages: List[(MessageStage, String)] = List((MessageStage.Sending, "Sending"),
    (MessageStage.Sent, "Sent, 2:12 PM"), (MessageStage.Delivered, "Delivered, 2:13 PM"),
    (MessageStage.Read, "Read by Ann and Bo; delivered to Cy"))

  def run(): Unit = {
    if (Platform.launchArg("rtl") == "1") everyui.i18n.Direction.set(true)
    if (Platform.launchArg("theme") == "light") Theme.palette @= Palette.light
    ui.backgroundColor := Theme.background()
    val you = Participant("u-you", "You")
    val ann = Participant("u-ann", "Ann")
    val at = Clock.real() - 3600000L
    def mark(i: Int): Option[MessageMark] = Some(MessageMark(stages(i)._1, stages(i)._2))
    def mine(id: String, text: String, minutes: Int, stage: Int, timed: Boolean = true): ChatEntry.Message =
      ChatEntry.message(id, you, self = true, text, if (timed) Some(at + minutes * 60000L) else None, mark = mark(stage))
    val last = mine("last", "On my way", 34, 0)
    last.mark @= Some(MessageMark(stages(0)._1, stages(0)._2, moving = Platform.launchArg("still") != "1"))
    val entries: Var[Vector[ChatEntry]] = Var(Vector(
      ChatEntry.message("a1", ann, self = false, "Where shall we meet?", Some(at)),
      mine("m1", "By the fountain", 1, 3),
      mine("m2", "At noon", 2, 3),
      mine("m3", "Bring the map, the one with the paths we marked last summer, and something to eat: the café there " +
        "is shut until the weekend and I do not want to walk back for lunch.", 3, 2),
      mine("m4", "And a coat", 4, 1),
      mine("m5", "No time on this one", 5, 2, timed = false),
      ChatEntry.message("a2", ann, self = false, "Will do", Some(at + 30 * 60000L)),
      mine("m6", "Leaving now", 33, 2),
      last))
    val chat = new ChatView(entries)
    Platform.launchArg("look") match {
      case "rows" => chat.transcript.conversationLook @= Transcript.looks.plainRows
      case "compact" => chat.transcript.conversationLook @= Transcript.looks.compact
      case _ => ()
    }
    if (Platform.launchArg("times") == "0") chat.transcript.footTimes @= false
    if (Platform.launchArg("under") == "1") {
      entries().collect { case m: ChatEntry.Message => m }.foreach { m =>
        if (m.id == "m2") m.reactions @= List(ChatReaction("👍", 2, mine = false))
        if (m.id == "m4") m.replies @= List(QuickReply("Yes, a coat", () => ()), QuickReply("No need", () => ()))
      }
      chat.transcript.reactionsEnabled @= true
    }
    if (Platform.launchArg("place") == "under") chat.transcript.markPlace @= MarkPlace.Under
    chat.size.width := ui.size.width()
    chat.size.height := ui.size.height()
    ui.children += chat
    // the frames a change of glyph is stepped by, which an app's screens run (`ScreenManager`)
    var before = Platform.ticks()
    Frames.run(_ => {
      val now = Platform.ticks()
      ui.update(math.min((now - before) / 1000.0, 0.05))
      before = now
    }, () => ui.needsFrames, () => ())
    if (Platform.launchArg("still") != "1") on(last, 1)
    Platform.log("marks ok")
  }

  private def on(m: ChatEntry.Message, stage: Int): Unit = Platform.after(Platform.launchArg("step").toDoubleOption.getOrElse(1.5), () => {
    m.mark @= Some(MessageMark(stages(stage)._1, stages(stage)._2, moving = stage + 1 < stages.length))
    if (stage + 1 < stages.length) on(m, stage + 1) else Platform.log("marks read")
  })
}
