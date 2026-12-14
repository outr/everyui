package everyui.render

/** How a push's notification is drawn (`PushAccess`): its words in full (BigTextStyle), a picture under them
  * (BigPictureStyle: a push's `picture` that came in time), a group summary's lines (InboxStyle), or a conversation's
  * messages (MessagingStyle, a picture inside its message). Chosen apart from Android's classes, so that the choice is
  * checked on the JVM (NoticeImageSpec). */
private[render] enum NoticeLook {
  case Words, Picture, Lines, Conversation
}

private[render] object NoticeLook {
  /** The look of a notification that is a conversation's message (`conversation`), a summary with lines
    * (`summaryLines`) or neither, with or without a picture that came in time (`picture`): a conversation's picture
    * goes inside its message, a summary lists its group, and a plain notice with a picture shows it. */
  def of(conversation: Boolean, summaryLines: Boolean, picture: Boolean): NoticeLook =
    if (conversation) Conversation else if (summaryLines) Lines else if (picture) Picture else Words
}
