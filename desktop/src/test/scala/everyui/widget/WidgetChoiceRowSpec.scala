package everyui.widget

import everyui.{Color, FxSpec, ui}
import everyui.font.MaterialIcon
import reactify.Var

/** A widget's choice in its configure screen with its picture: a radio button where the kind takes one, following what
  * is chosen, with the picture between the button and its label. */
class WidgetChoiceRowSpec extends FxSpec {
  "A choice of one" should {
    "be a radio button that follows what is chosen" in {
      val (chosen, row, plain) = fx {
        ui.children.clear()
        val chosen = Var(false)
        val ada = WidgetChoice("ada", "Ada", picture = Some(WidgetPicture.Disc(MaterialIcon.Mail, Color.White)))
        val row = new WidgetChoiceRow(ada, true, chosen(), () => (), 300.0)
        val plain = new WidgetChoiceRow(WidgetChoice("ada", "Ada"), false, chosen(), () => (), 300.0)
        ui.children ++= List(row, plain)
        (chosen, row, plain)
      }
      fx(row.semantics().role) shouldBe "radio"
      fx(row.semantics().label) shouldBe "Ada"
      fx(row.semantics().checked) shouldBe Some(false)
      fx(plain.semantics().role) shouldBe "checkbox"
      fx(chosen @= true)
      fx(row.semantics().checked) shouldBe Some(true)
      // its button, its picture and its words, one after another
      val at = fx(row.children().map(_.position.left()).toList)
      at should have size 3
      at shouldBe at.sorted
      fx(plain.children().size) shouldBe 2
      fx(ui.children.clear())
    }
  }
}
