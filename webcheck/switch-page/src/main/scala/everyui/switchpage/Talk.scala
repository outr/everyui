package everyui.switchpage

/** One of the page's conversations, as Voidcraft's sidebar lists them: a long title (cut to its row), who it is with,
  * the last message's first words, when, how many unread, and the workspace it is in. */
case class Talk(id: String, title: String, persona: String, last: String, time: Long, unread: Int, workspace: Int)
