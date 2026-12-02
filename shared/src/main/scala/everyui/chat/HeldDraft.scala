package everyui.chat

import reactify.*

/** A message in a [[Composer]]'s queue that the app holds rather than the composer (`Composer.held`): one already sent
  * and waiting elsewhere (a server holding it for a coding agent's next step), shown in the queue's strip before the
  * composer's own, never sent by the composer, never moved. `id` is what it is known by (a chip held under the same id
  * is kept as it changes); `draft` its words and files; `line` a muted line of words under it, followed as it changes
  * ("Queued: takes it in at its next step", moving with the clock), none while empty; `author` who wrote it, where
  * that is not the person ("Ann: …"). What can be done to it is the app's (`Composer.draftActions`, handed it as
  * `QueuedCtx.held`): an Edit and a Remove of the app's own, under the ids "queue.edit" and "queue.remove", are what a
  * press on it, E and Delete do. */
final case class HeldDraft(id: String, draft: Draft, line: Val[String] = Val(""), author: Option[String] = None)
