package everyui.app

import everyui.access.LiveRegions
import everyui.component.types.{SemanticRange, Semantics}
import everyui.component.{Button, Container, Dialog, TextView}
import everyui.render.Platform
import everyui.ui

/** What a screen reader that reads no tree of its own is told as the focus moves (`everyui.access.Spoken`): a Roku's
  * Audio Guide. A heading, a button its hint describes, a check box, a slider named by the words beside it and an
  * announcement, the focus put on each in turn. Launched with `speech=heard`, a Roku says on its console what the
  * guide is told (roku/demoCheck reads it there):
  *
  *   [audio guide] Speech check, heading, level 1
  *   [audio guide] Save, button. Saves your changes
  *   [audio guide] Remember me, check box, checked
  *   [audio guide] Volume, slider, 40%
  *   [audio guide] Saved
  *   [ui] speech done
  *
  * With `dialog=1` a dialog then goes up over them (`[ui] speech dialog up`), and what it covers is hidden from a
  * screen reader (`readerHidden`: VoiceOver passes over it, tvos/macCheck reads it so), and goes down as its
  * button (Stay, which has the focus) is pressed (`[ui] speech dialog down`), what it covered read again.
  */
object SpeechDemo {
  def run(): Unit = {
    val heading = part(40.0, Semantics.heading(1))
    heading.children += TextView("Speech check")
    val save = part(100.0, Semantics.button("Save"))
    val hint = TextView("Saves your changes")
    hint.position.left @= 240.0
    hint.position.top @= 110.0
    save.describedBy @= Some(hint)
    val check = part(160.0, Semantics.checkbox("Remember me", checked = true))
    val volume = TextView("Volume")
    volume.position.left @= 240.0
    volume.position.top @= 230.0
    val slider = part(220.0, Semantics("slider", range = Some(SemanticRange(40.0, 0.0, 100.0, "40%"))))
    slider.labelledBy @= Some(volume)
    ui.children ++= List(heading, save, hint, check, volume, slider)
    val order = List(heading, save, check, slider)
    order.zipWithIndex.foreach { case (c, i) => Platform.after(0.5 + i * 0.5, () => c.focus()) }
    Platform.after(0.5 + order.size * 0.5, () => LiveRegions.say("Saved"))
    Platform.after(1.0 + order.size * 0.5, () => Platform.log("speech done"))
    if (Platform.launchArg("dialog") == "1") Platform.after(1.5 + order.size * 0.5, () => {
      val dialog = new Dialog("Leave without saving?")
      val stay = new Button("Stay", () => {
        dialog.close()
        Platform.log("speech dialog down")
      })
      dialog.buttons.children += stay
      dialog.show(stay)
      Platform.log("speech dialog up")
    })
  }

  // a box the focus can reach, `top` down, that is what `semantics` says
  private def part(top: Double, semantics: Semantics): Container = {
    val c = new Container
    c.position.left @= 40.0
    c.position.top @= top
    c.size.width @= 180.0
    c.size.height @= 44.0
    c.focusable @= true
    c.semantics @= semantics
    c
  }
}
