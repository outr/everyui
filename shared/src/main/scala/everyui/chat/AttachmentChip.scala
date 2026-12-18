package everyui.chat

import everyui.component.*
import everyui.component.types.Semantics
import everyui.event.{Key, KeyEvent}
import everyui.font.MaterialIcon
import everyui.i18n.Words
import everyui.image.PictureLoad
import everyui.theme.{FocusLook, Icons, Theme}
import reactify.*

/** A file waiting to go with a message, in a [[Composer]]: a small picture of it where it is one (else a file's
  * glyph), its name, its size, and a button that takes it off (`remove`). With `open`, the picture and the words are
  * one button (`body`), named `previewLabel` and the file's name, that a click, a tap, Enter or Space opens; without,
  * they are no button at all. Its × is its own "Remove" button, after it. */
class AttachmentChip(val attachment: Attachment, removeLabel: String, remove: () => Unit,
                     points: Double = Theme.typeScale().size(Theme.typeScale().small, 13.0),
                     previewLabel: String = Words("composer.preview"), open: Option[() => Unit] = None)
  extends Container {
  private val side = points * 2.4
  private val tile = new Container {
    size.width @= side
    size.height @= side
    radius @= Theme.shape().of(6.0)
    backgroundColor := Theme.control()
  }
  private val glyph = new MaterialIconView(if (attachment.image) MaterialIcon.Image else MaterialIcon.Description, side * 0.6)
  glyph.color := Theme.muted()
  glyph.position.center := tile.size.center()
  glyph.position.middle := tile.size.middle()
  tile.children += glyph
  // (a preview that fails leaves the glyph, and is asked for again by itself: `PictureLoad`)
  attachment.preview.filter(_ => attachment.image).foreach { source =>
    new PictureLoad(this, loaded => {
      val scale = math.min(side / loaded.width, side / loaded.height)
      val picture = new ImageView
      picture.sizedByPicture @= false
      picture.image @= loaded
      picture.alt @= attachment.name
      picture.size.width @= loaded.width * scale
      picture.size.height @= loaded.height * scale
      picture.position.left @= (side - loaded.width * scale) / 2.0
      picture.position.top @= (side - loaded.height * scale) / 2.0
      tile.children -= glyph
      tile.children += picture
      // (the icon it stood in for let go: bound to the theme's colour, it was held by it)
      glyph.dispose()
    }).load(source)
  }
  private val name = new TextView {
    content @= attachment.name
    font.size @= points
    color := Theme.text()
    maxWidth @= points * 12.0
    // a chip is a line tall: its name cut short, and read whole in its tip
    textOverflow @= everyui.component.types.TextOverflow.Ellipsis
    tooltip := (if (elided()) attachment.name else "")
  }
  private val weight = new TextView {
    content @= Attachment.sizeText(attachment.size)
    font.size @= points * 0.85
    color := Theme.muted()
  }
  /** Whether a press opens it (`open`). */
  val opens: Boolean = open.nonEmpty
  /** The picture and the words: the button that opens it, where it opens. */
  val body: Container = new Container {
    layout @= Some(everyui.layout.HorizontalLayout(points * 0.6, middle = true))
    padding @= 0.0
    radius @= Theme.shape().of(6.0)
    children ++= List(tile, Column(Theme.density().of(1.0))(name, weight))

    // Space opens it, as Enter does
    override def keepsEvent(e: KeyEvent): Boolean = (opens && e.key == Key.Space) || super.keepsEvent(e)
  }
  /** What takes it off the message. */
  val removal: IconButton = new IconButton(Icons.close(), removeLabel + " " + attachment.name, remove)

  open.foreach { press =>
    body.focusable @= true
    // clicked beside the field being written in, it takes nothing from it: the viewer gives the focus back there
    body.clickLeavesFocus = true
    body.tapSlop @= true
    body.cursor @= "pointer"
    body.backgroundColor :=
      (if (body.focusShown()) FocusLook.fillOf(Theme.controlLit())
      else if (body.event.pointer.over()) Theme.controlLit() else everyui.Color.Clear)
    body.semantics @= Semantics.button(previewLabel + " " + attachment.name)
    body.event.click.attach { e =>
      e.consume()
      press()
    }
    body.event.key.down.attach(e => if (e.key == Key.Space) press())
  }

  padding @= Theme.density().of(4.0)
  layout @= Some(everyui.layout.HorizontalLayout(points * 0.6, middle = true))
  radius @= Theme.shape().corner(Theme.shape().chip, 10.0)
  backgroundColor := Theme.surface()
  borderColor := Theme.border()
  borderWidth @= 1.0
  semantics @= Semantics.listItem
  children ++= List(body, removal)

  override def kind: String = "AttachmentChip"
}
