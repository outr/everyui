package everyui.widget

import everyui.Color
import everyui.component.{Component, Container, ImageView, MaterialIconView, TextView}
import everyui.component.types.FontWeight
import everyui.font.MaterialIcon
import everyui.theme.Theme
import reactify.*

/** A widget's picture (`WidgetPicture`) as a component `side` square, for the app's own screens: beside a choice in a
  * widget's configure screen (`WidgetChoice.picture`). Nothing is said of it: what it stands beside says it. */
object WidgetPictureView {
  def apply(picture: WidgetPicture, side: Double): Component = WidgetPicture.core(picture) match {
    case WidgetPicture.Icon(icon) => centred(icon, side, side * 0.7, Theme.text())
    case WidgetPicture.Disc(icon, colour) =>
      val disc = centred(icon, side, side * 0.6, Color.White)
      disc.backgroundColor @= colour
      disc.radius @= side / 2.0
      disc
    case letter: WidgetPicture.Letter => lettered(letter, side, corner(picture, side))
    case WidgetPicture.Url(url) => pictured(url, side, picture)
    case WidgetPicture.Asset(path) => pictured(path, side, picture)
    case data: WidgetPicture.Data => pictured(WidgetPicture.address(data), side, picture)
    // (`core` leaves none)
    case WidgetPicture.Round(inner) => apply(inner, side)
  }

  private def centred(icon: MaterialIcon, side: Double, points: Double, tone: => Color): Container = {
    val box = new Container
    box.size.width @= side
    box.size.height @= side
    val glyph = new MaterialIconView(icon, points)
    glyph.color := tone
    glyph.position.left @= (side - points) / 2.0
    glyph.position.top @= (side - points) / 2.0
    glyph.readerHidden @= true
    box.children += glyph
    box
  }

  // as an avatar draws one (`everyui.chat.Avatar`)
  private def lettered(letter: WidgetPicture.Letter, side: Double, corner: Double): Component = {
    val box = new Container
    box.size.width @= side
    box.size.height @= side
    box.radius @= corner
    box.backgroundColor @= letter.colour
    val words = new TextView
    words.content @= WidgetPicture.initial(letter)
    words.font.size @= side * 0.44
    words.font.weight @= FontWeight.SemiBold
    words.color @= WidgetPicture.ink(letter)
    words.position.center := side / 2.0
    words.position.middle := side / 2.0
    words.readerHidden @= true
    box.children += words
    box
  }

  private def corner(picture: WidgetPicture, side: Double): Double = picture match {
    case _: WidgetPicture.Round => side / 2.0
    case _ => 0.0
  }

  private def pictured(source: String, side: Double, picture: WidgetPicture): Component = {
    val view = new ImageView
    view.sizedByPicture @= false
    view.size.width @= side
    view.size.height @= side
    view.radius @= corner(picture, side)
    view.load(source)
    view
  }
}
