package everyui.qt

import everyui.Color
import everyui.component.{Container, TextView}
import everyui.render.Platform

/** A colour emoji drawn large on white (😀, 160 points, its face whichever the layer draws it in), and what came of each
  * face of the launch's fonts/ as the layer loaded it (`eui_load_font`: 0 taken, 2 a colour face this Qt draws as
  * nothing, left out), logged as `emoji faces <file>=<result> ... on Qt <version>` and `emoji up`: QtFloorEmojiSpec reads
  * it on Qt 6.4, and the face's colour at the emoji's middle (`shows`). */
object EmojiDemo {
  def run(): Unit = {
    val page = new Container
    page.size.width @= 480.0
    page.size.height @= 320.0
    page.backgroundColor @= Color.White
    val face = TextView("😀", 160.0, Color.Black)
    // (the colour emoji family itself, registered: a system face with a plain one, DejaVu Sans on the floor, is taken
    // before it by Qt 6.4, which prefers no colour face for an emoji over the text's own)
    everyui.font.Faces.register(new everyui.font.Face("Noto Color Emoji", 400, "NotoColorEmoji-CBDT-subset.ttf", 2048.0,
      1900.0, 500.0))
    face.font.family @= "Noto Color Emoji"
    face.position.left @= 40.0
    face.position.top @= 40.0
    page.children += face
    everyui.ui.children += page
    val fonts = Option(new java.io.File(Host.assets, "fonts").listFiles()).getOrElse(Array.empty[java.io.File])
      .filter(_.getName.endsWith(".ttf")).sortBy(_.getName)
    Platform.log("emoji faces " + fonts.map(f => f.getName + "=" + Platform.fontFile(f.getAbsolutePath).toString)
      .mkString(" ") + " on " + Host.getStr(0L, Ids.Toolkit))
    Platform.after(0.5, () => Platform.log("emoji up at " + face.position.left().toString + " " +
      face.position.top().toString + " " + face.size.width().toString + " " + face.size.height().toString))
  }
}
