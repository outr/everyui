package everyui.render

import javafx.scene.text.Text

/** A text node's `Text` (`Nodes.text`), labelled and described by other nodes as JavaFX lets it be (`Related`). */
final class RelatedText extends Text with Related {
  override def queryAccessibleAttribute(attribute: javafx.scene.AccessibleAttribute, parameters: Object*): Object =
    answered(attribute, super.queryAccessibleAttribute(attribute, parameters*))
}
