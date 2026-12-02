package everyui.render

import javafx.scene.layout.Pane

/** A container's pane (`Nodes.container`), labelled and described by other nodes as JavaFX lets it be (`Related`). */
final class RelatedPane extends Pane with Related {
  override def queryAccessibleAttribute(attribute: javafx.scene.AccessibleAttribute, parameters: Object*): Object =
    answered(attribute, super.queryAccessibleAttribute(attribute, parameters*))
}
