package everyui.text

import everyui.chat.{Completion, CompletionTrigger, TriggerWord}
import everyui.component.InputView
import everyui.emoji.{Emoji, EmojiTyped}
import everyui.render.Platform
import reactify.*

/** Emoji made as a field's words are typed (`Emoji.convertTyped`), the same in a [[everyui.chat.Composer]], a
  * [[TextArea]] and a [[everyui.component.TextInput]], on every platform: an emoji's `:name:` becomes the emoji as its
  * closing colon is typed (`shortcodes`), a face (`:)`) as a space or a new line is typed after it (`faces`), and a
  * Backspace straight after either puts back what was typed. `value` is the field's words: what the person types is
  * handed to `typed`, and any other change to `value` (the app's) converts nothing; nor does a paste (the platform's
  * field says it heard one: `InputView.takePaste`), whose words are never converted, by typing after them or as they
  * are sent. A conversion is made a turn after the change it answers (the platform's field is still making it), where
  * nothing has changed the words since, the caret of the platform's field (`input`) put after it. While an input method is still composing words in the field
  * (`InputView.composing`: a phone's keyboard) nothing is converted, and once it has committed them the change since
  * the words it last committed is converted as one. */
private[everyui] class EmojiTyping(value: Var[String], input: Option[InputView], shortcodes: () => Boolean,
                                   faces: () => Boolean) {
  // the words as they were before the last change heard, and what it came to
  private var before = value()
  private var state = EmojiTyped.none
  // whether the change being heard is one the person typed, or one this makes itself
  private var typing = false
  private var turning = false

  value.attach { now =>
    if (turning || (!shortcodes() && !faces())) {
      before = now
      if (!turning) state = EmojiTyped.none
    }
    // (an input method's words not yet committed: the words before them kept, to compare the committed ones with)
    else if (!(typing && input.exists(_.composing))) {
      val was = before
      before = now
      // a paste the field heard landing just before this change, which is it: never converted, and what it put in
      // never is (`Emoji.convertTyped`'s `pasted`). Several characters put in at once without one (an input method's
      // commit, autocorrect) are typed, so a face the person closes with a space still converts
      val paste = typing && input.flatMap(_.takePaste()).exists(w => Emoji.landed(was, now, w))
      state = Emoji.convertTyped(was, now, input.map(_.caret).getOrElse(now.length), state, shortcodes(), faces(), typing,
        paste)
      if (state.text != now) swap(now, state.text, state.caret)
    }
  }

  /** `now`, as the person typed it, put in `value`, and converted where it closes a name or a face. */
  def typed(now: String): Unit = {
    typing = true
    try value @= now finally typing = false
  }

  /** `text` as it is sent: a face it ends with made its emoji (`Emoji.convertSent`), where faces are made. */
  def sent(text: String): String = if (faces()) Emoji.convertSent(text, state) else text

  /** The face `value` ends with made its emoji in it, as it is sent (`sent`). */
  def send(): Unit = {
    val now = value()
    val next = sent(now)
    if (next != now) {
      turning = true
      state = state.copy(text = next, caret = next.length, converted = None)
      try value @= next finally turning = false
      input.foreach(_.moveCaret(next.length))
    }
  }

  // `next` in place of the words, the caret at `caret`, a turn after the change it answers, where nothing has changed
  // them since
  private def swap(was: String, next: String, caret: Int): Unit = Platform.later(() => if (value() == was) {
    turning = true
    try value @= next finally turning = false
    input.foreach(f => Platform.later(() => f.moveCaret(caret)))
  })
}

private[everyui] object EmojiTyping {
  /** The emoji name being typed at `caret` in `text`: a colon after a space or at the start, and two letters of a name
    * after it, up to the caret, with no colon closing it; not in code, a link or an address (`Emoji.plainAt`). */
  def nameAt(text: String, caret: Int): Option[TriggerWord] =
    TriggerWord.at(text, caret, List(CompletionTrigger(':'))).filter(w => w.prefix.length >= 2 &&
      w.prefix.forall(Emoji.nameChar) && text.substring(w.start + 1, w.end).indexOf(':') < 0 && Emoji.plainAt(text, w.start))

  /** The emoji whose names start with `prefix`, best first, as completions: each its emoji and its name, the emoji
    * what goes in; the app's own (`everyui.emoji.CustomEmoji`) by their pictures, their `:name:` going in. */
  def completions(prefix: String, limit: Int = 8): Vector[Completion] =
    Emoji.search(prefix, limit).map(e => Emoji.customOf(e) match {
      case Some(c) => Completion(c.code, c.code, picture = Some(c.source))
      case None => Completion(e.emoji + "  :" + e.shortcodes.headOption.getOrElse("") + ":", e.emoji)
    })
}
