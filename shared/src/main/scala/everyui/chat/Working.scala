package everyui.chat

/** Somebody at work on the conversation's behalf, shown over the composer while they are: `who` is doing `what`
  * ("thinking", "searching the web") and has been since `since` (epoch milliseconds), which is shown as a live elapsed
  * time; `cancel`, where it can be stopped, is offered as a control that calls it. `id` tells one piece of work from
  * another, as several agents can be at it at once.
  *
  * `detail` is more about it, where there is any (a model's summary of its reasoning, the step a tool is on): plain
  * text, drawn in a transcript's row (`ChatView.workingInline`) under `what` in the theme's muted tone, italic unless
  * the app's look says otherwise (`WorkingViewLook.detailItalic`), cut to `Transcript.workingDetailLines` lines behind
  * its own Show more. Given again under the same `id`, it changes where it is; None takes it and its room away. */
case class Working(id: String, who: Participant, what: String, since: Long, cancel: Option[() => Unit] = None,
                   detail: Option[String] = None)
