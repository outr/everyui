package everyui.i18n

import everyui.audio.CaptureEnd
import everyui.chat.Composer
import everyui.component.{Component, Container, IconButton, MediaTrack, Modal}
import everyui.emoji.{CustomEmoji, EmojiWords}
import everyui.kit.ImageViewer
import everyui.push.PushChannel
import everyui.{FxSpec, ui}

/** What the shared components say of their own, with no words from the app, is in Words: a composer's empty field, the
  * image viewer's download button, a media track's name, the app's emoji in the group it did not name, the push
  * channel a push names none of, and the button that closes an empty group of tabs. Each says it in the language in
  * use, never in English alone. */
class ComponentWordsSpec extends FxSpec {
  private def all(c: Component): Vector[Component] = c +: (c match {
    case k: Container => k.children().flatMap(all)
    case _ => Vector.empty
  })

  /** `f` in language `code`, the language put back after. */
  private def in[T](code: String)(f: => T): T = {
    val was = fx(Strings.language())
    try {
      fx(Strings.language @= Language(code, code, code))
      fx(f)
    }
    finally fx(Strings.language @= was)
  }

  "A composer" should {
    "say Message in the language in use, following a change of it, until the app says its own" in {
      val c = fx(new Composer(_ => (), touch = false))
      in("en")(c.placeholder()) shouldBe "Message"
      in("de")(c.placeholder()) shouldBe "Nachricht"
      in("zh_Hant")(c.placeholder()) shouldBe "訊息"
      fx(c.placeholder @= "Ask anything")
      in("de")(c.placeholder()) shouldBe "Ask anything"
    }
  }

  "A microphone that failed" should {
    "say so in the language in use, with what the platform said of it in the log alone" in {
      val was = everyui.scribe.forward
      var logged = List.empty[String]
      everyui.scribe.forward = (_, line) => logged = line :: logged
      try {
        val said = "AbortError: Failed to load worklet module script"
        in("en")(CaptureEnd.broke(said)) shouldBe CaptureEnd.Failed("The microphone couldn't be used.")
        in("de")(CaptureEnd.broke(said)) shouldBe CaptureEnd.Failed("Das Mikrofon konnte nicht verwendet werden.")
        logged.count(_.contains(said)) shouldBe 2
      }
      finally everyui.scribe.forward = was
    }
  }

  "The image viewer" should {
    "name its download button in the language in use" in {
      fx {
        while (Modal.showing) Modal.close()
        ui.children.clear()
      }
      in("fr") {
        new ImageViewer(List("file:///nowhere.png"), 0).open()
        val tips = all(Modal.top.get).collect { case b: IconButton => b.tooltip() }
        Modal.close()
        tips
      } shouldBe Vector("Télécharger l'image")
    }
  }

  "A media track" should {
    "be named in the language in use" in {
      in("fr")(MediaTrack("a1", MediaTrack.Audio, "de").name) shouldBe "Allemand"
      in("fr")(MediaTrack("t1", MediaTrack.Text, "eng", format = "SRT").name) shouldBe "Anglais (SRT)"
      in("fr")(MediaTrack("t2", MediaTrack.Text, format = "PGS").name) shouldBe "Sous-titres (PGS)"
      in("fr")(MediaTrack("2", MediaTrack.Audio).name) shouldBe "Piste audio 2"
      in("de")(MediaTrack("3", MediaTrack.Text).name) shouldBe "Untertitelspur 3"
      in("en")(List(MediaTrack("a", MediaTrack.Audio, "ja").name, MediaTrack("2", MediaTrack.Audio).name,
        MediaTrack("3", MediaTrack.Text).name, MediaTrack("4", MediaTrack.Text, format = "PGS").name)) shouldBe
        List("Japanese", "Audio 2", "Text 3", "Subtitles (PGS)")
      // a tag it does not know is said as it was given; one written by the file is the file's
      in("fr")(MediaTrack("x", MediaTrack.Audio, "qaa").name) shouldBe "qaa"
      in("fr")(MediaTrack("y", MediaTrack.Audio, "fr", "Commentaire").name) shouldBe "Commentaire"
      // every language it knows by name has a name in every language Words ships
      for (code <- Words.languages.keys; tag <- List("en", "fr", "es", "de", "it", "pt", "nl", "ja", "ko", "zh", "ru",
             "pl", "sv", "da", "no", "fi", "cs", "hu", "tr", "ar", "he", "hi", "th", "el")) {
        withClue(code + " " + tag + ": ")(in(code)(MediaTrack.languageName(tag)) should not startWith "language.")
      }
    }
  }

  "The app's emoji" should {
    "show the group it did not name as Custom in the language in use, and its own groups as named" in {
      in("es")(EmojiWords.group(CustomEmoji.defaultGroup)) shouldBe "Personalizados"
      in("es")(EmojiWords.group("Team")) shouldBe "Team"
      in("en")(EmojiWords.group(CustomEmoji("parrot", "/p.png").group)) shouldBe "Custom"
    }
  }

  "A group of tabs" should {
    "name the button that closes an empty group in the language in use" in {
      in("de")(everyui.kit.TabGroups.closeGroupWord) shouldBe "Gruppe schließen"
      in("en")(everyui.kit.TabGroups.closeGroupWord) shouldBe "Close Group"
    }
  }

  "A push's default channel" should {
    "be named in the language in use" in {
      in("it")(PushChannel.default) shouldBe PushChannel("everyui.push", "Notifiche")
      in("en")(PushChannel.default.name) shouldBe "Notifications"
    }
  }
}
