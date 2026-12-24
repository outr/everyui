package everyui.sbt

/** The layouts that play an app's effects over its notices (`everyuiNoticeEffects`), written from its build: a notice is
  * drawn in Android's own process from layouts alone, where nothing can be told which picture to play, so each effect has
  * a layout of its own that names it. The plugin's tasks write them (EveryUIPlugin); what is here is the text of each. */
object AndroidEffects {
  private val android = "xmlns:android=\"http://schemas.android.com/apk/res/android\""

  /** The layout of the effect `name` (`everyui.render.NoticeViewRules.effect`), and its animations. */
  def layoutName(name: String): String = "everyui_widget_effect_" + name

  /** What is wrong with the effects as declared, each said, `drawables` giving the text of a drawable of the app's by its
    * name; none where they can be written. */
  def problems(effects: Seq[AndroidEffect], drawables: String => Option[String]): Seq[String] = {
    val doubled = effects.groupBy(_.name).collect {
      case (name, all) if all.size > 1 => s"notice effect \"$name\" is declared twice"
    }
    doubled.toSeq.sorted ++ effects.flatMap { e =>
      val name = if (e.name.matches("[a-z][a-z0-9_]*")) Nil
        else Seq(s"notice effect \"${e.name}\": a name is lower case letters, digits and _, from a letter (a resource name)")
      val time = if (e.milliseconds > 0 && e.milliseconds <= 10000) Nil
        else Seq(s"notice effect \"${e.name}\": it plays for 1 to 10000 milliseconds, not ${e.milliseconds}")
      val picture = drawables(e.name) match {
        case None => Seq(s"notice effect \"${e.name}\": there is no drawable/${e.name}.xml among the app's resources")
        case Some(xml) if !xml.contains("<animated-vector") =>
          Seq(s"notice effect \"${e.name}\": drawable/${e.name}.xml is no animated-vector")
        case Some(xml) if endless.findFirstIn(xml).nonEmpty =>
          Seq(s"notice effect \"${e.name}\": it repeats without end, and would be drawn, unseen, as long as the shade is open")
        case Some(_) if size(e.name, drawables).isEmpty =>
          Seq(s"notice effect \"${e.name}\": its vector has no android:width and android:height in dp")
        case Some(_) => Nil
      }
      name ++ time ++ picture
    }
  }

  private val endless = "android:repeatCount\\s*=\\s*\"(infinite|-1)\"".r
  private val vector = "(?s)<vector\\b[^>]*>".r
  private val elsewhere = "(?s)<animated-vector\\b[^>]*\\bandroid:drawable\\s*=\\s*\"@drawable/([a-z0-9_]+)\"".r

  /** The width and the height of the vector the effect `name` moves, in dp: written in its own file, or in the drawable
    * that names. */
  def size(name: String, drawables: String => Option[String]): Option[(String, String)] =
    drawables(name).flatMap { xml =>
      val drawn = vector.findFirstIn(xml).orElse(
        elsewhere.findFirstMatchIn(xml).flatMap(m => drawables(m.group(1))).flatMap(x => vector.findFirstIn(x)))
      for (tag <- drawn; width <- length(tag, "width"); height <- length(tag, "height")) yield (width, height)
    }

  private def length(tag: String, side: String): Option[String] =
    ("android:" + side + "\\s*=\\s*\"([0-9]+(?:\\.[0-9]+)?)(?:dp|dip)\"").r.findFirstMatchIn(tag).map(_.group(1))

  /** The files of the effect `e`, `width` by `height` dp, by their paths among the resources.
    *
    * A ProgressBar with no end starts an animated vector by itself, in the shade's process, as nothing of the app's could.
    * It starts it again each time the shade is opened, so it stands far out of sight, and an animation that Android runs
    * once, as the views are first drawn, holds it in its place for as long as it plays. (Not its last frame kept, which
    * Android forgets as it takes the views off its window and puts them back.) It has the vector's own size, which it would
    * be fitted to otherwise, at the left whichever way the language is written, as the vector is drawn from there. */
  def files(e: AndroidEffect, width: String, height: String): Seq[(String, String)] = {
    val name = layoutName(e.name)
    val head = "<?xml version=\"1.0\" encoding=\"utf-8\"?>\n" +
      s"<!-- The notice effect \"${e.name}\", written by sbt-everyui from everyuiNoticeEffects. -->\n"
    Seq(
      s"layout/$name.xml" -> (head +
        s"""<FrameLayout $android
           |  android:layout_width="${width}dp"
           |  android:layout_height="${height}dp"
           |  android:layout_gravity="top|left"
           |  android:layoutAnimation="@anim/${name}_once">
           |  <ProgressBar
           |    style="@android:style/Widget.Material.ProgressBar"
           |    android:layout_width="match_parent"
           |    android:layout_height="match_parent"
           |    android:importantForAccessibility="no"
           |    android:indeterminate="true"
           |    android:indeterminateDrawable="@drawable/${e.name}"
           |    android:indeterminateOnly="true"
           |    android:indeterminateTint="@null"
           |    android:maxWidth="${width}dp"
           |    android:maxHeight="${height}dp"
           |    android:minWidth="1dp"
           |    android:minHeight="1dp"
           |    android:translationY="-10000px" />
           |</FrameLayout>
           |""").stripMargin,
      s"anim/$name.xml" -> (head +
        s"""<translate $android
           |  android:duration="${e.milliseconds}"
           |  android:fromXDelta="0"
           |  android:fromYDelta="10000"
           |  android:toXDelta="0"
           |  android:toYDelta="10000" />
           |""").stripMargin,
      s"anim/${name}_once.xml" -> (head +
        s"""<layoutAnimation $android
           |  android:animation="@anim/$name"
           |  android:delay="0%" />
           |""").stripMargin)
  }
}
