package everyui.render

import javafx.scene.image.ImageView

/** A picture's `ImageView` (`Nodes.image`), labelled and described by other nodes as JavaFX lets it be (`Related`). */
final class RelatedImage extends ImageView with Related {
  override def queryAccessibleAttribute(attribute: javafx.scene.AccessibleAttribute, parameters: Object*): Object =
    answered(attribute, super.queryAccessibleAttribute(attribute, parameters*))
}
