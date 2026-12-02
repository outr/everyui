package everyui.access

import everyui.component.*
import everyui.component.types.{SemanticRange, Semantics}
import everyui.i18n.{Language, Strings}
import everyui.FxSpec

/** What a screen reader that reads no tree of its own is told as the focus lands (`Spoken`: a Roku's Audio Guide, and
  * tvOS's VoiceOver for the name and hint it cannot find): a component's name, else the words of what labels it on the
  * screen; what it is, a heading with its level; how it stands; out of use or wrong; and its description, then the
  * words of what describes it on the screen, in the app's language. */
class SpokenSpec extends FxSpec {
  private def box(semantics: Semantics): Container = {
    val c = new Container
    c.semantics @= semantics
    c
  }

  "What the focus landing says" should {
    "be a part's name, what it is and how it stands, then its description and what describes it" in fx {
      val heading = box(Semantics.heading(2))
      heading.children += TextView("Details")
      Spoken.focus(heading) shouldBe "Details, heading, level 2"
      val save = box(Semantics.button("Save"))
      Spoken.focus(save) shouldBe "Save, button"
      save.accessibleDescription @= "Ctrl+S"
      Spoken.focus(save) shouldBe "Save, button. Ctrl+S"
      save.describedBy @= Some(TextView("Saves your changes"))
      Spoken.focus(save) shouldBe "Save, button. Ctrl+S. Saves your changes"
      Spoken.describerOf(save) shouldBe "Saves your changes"
      Spoken.focus(box(Semantics.checkbox("Remember me", checked = false))) shouldBe "Remember me, check box, not checked"
      Spoken.focus(box(Semantics("switch", label = "Wi-Fi", checked = Some(true)))) shouldBe "Wi-Fi, switch, on"
      Spoken.focus(box(Semantics("button", label = "More", expanded = Some(false)))) shouldBe "More, button, collapsed"
      Spoken.focus(box(Semantics("option", label = "Apple", selected = Some(true)))) shouldBe "Apple, list item, selected"
      Spoken.focus(box(Semantics.slider("Volume", SemanticRange(40.0, 0.0, 100.0, "")))) shouldBe "Volume, slider, 40"
    }

    "name a part by what labels it on the screen where it has no name of its own" in fx {
      val slider = box(Semantics("slider", range = Some(SemanticRange(40.0, 0.0, 100.0, "40%"))))
      Spoken.focus(slider) shouldBe "slider, 40%"
      slider.labelledBy @= Some(TextView("Volume"))
      Spoken.nameOf(slider) shouldBe "Volume"
      Spoken.focus(slider) shouldBe "Volume, slider, 40%"
      // its own name first
      val named = box(Semantics.button("Mute"))
      named.labelledBy @= Some(TextView("Volume"))
      Spoken.nameOf(named) shouldBe "Mute"
    }

    "say a part out of use, and one that is wrong, and why" in fx {
      val send = box(Semantics.button("Send"))
      send.disabled @= true
      Spoken.focus(send) shouldBe "Send, button, unavailable"
      val email = box(Semantics("textbox", label = "Email"))
      email.invalid @= "Enter an email address"
      Spoken.focus(email) shouldBe "Email, text field, invalid entry. Enter an email address"
    }

    "be in the app's language" in fx {
      val was = Strings.language()
      try {
        Strings.language @= Language("de", "Deutsch", "German")
        Spoken.focus(box(Semantics.checkbox("Merken", checked = true))) shouldBe "Merken, Kontrollkästchen, aktiviert"
        val heading = box(Semantics.heading(1))
        heading.children += TextView("Übersicht")
        Spoken.focus(heading) shouldBe "Übersicht, Überschrift, Ebene 1"
      } finally Strings.language @= was
    }
  }
}
