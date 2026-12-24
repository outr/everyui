package everyui.render

import android.app.{Notification, PendingIntent}
import android.content.{ComponentName, Context}
import android.os.Build
import android.util.TypedValue
import android.view.{ContextThemeWrapper, View}
import android.widget.{FrameLayout, RemoteViews}
import everyui.push.{Notice, NoticeFit, NoticeTap}
import everyui.theme.Palette
import everyui.widget.{WidgetNode, WidgetTap, Widgets}

/** A notice's own look (`Notice.view`) set on its notification: its closed and opened views, drawn from a widget's
  * parts (`WidgetViews.notice`) inside Android's own frame (DecoratedCustomViewStyle), with what fits at the person's
  * text size as it is posted (`NoticeFit`), in the room the phone gives it (`NoticeViewRules.room`): each version is
  * made in the app's own process as the shade will make it, and measured. Android 7 and later; where it cannot be drawn (the app's build without the
  * layouts: sbt-everyui adds them where it names a `BackgroundApp` or widgets) the title and body show, as they do
  * wherever Android itself will not draw an app's view.
  *
  * Each part's tap is a PendingIntent of its own, told from the others, and from those of the notice drawn before it in
  * its place, by a request code and, from Android 10, an identifier (never by its extras, which Android does not tell them apart by): the closed view's and the opened
  * one's counted together. It takes no notification away. */
private[render] object NoticeViews {
  /** The request code's part of a view's first tap, past those of the notice's own press and its buttons. */
  private val firstTap = 100

  /** `notice`'s view set on `builder`, its taps under `key` (the notification's tag), their actions for `mark` alone
    * (`OngoingNotices.pending`); whether it was. */
  def set(context: Context, builder: Notification.Builder, notice: Notice, key: String, mark: String): Boolean =
    if (Build.VERSION.SDK_INT < 24) false
    else notice.view.exists { view =>
      try {
        val metrics = context.getResources.getDisplayMetrics
        val points = (p: Double) =>
          TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, p.toFloat, metrics).toDouble / metrics.density
        val wide = NoticeViewRules.width(context.getResources.getConfiguration.screenWidthDp)
        var taps = 0
        val pressing = (tap: WidgetTap) => {
          taps += 1
          press(context, notice.tag, key, tap, taps, mark)
        }
        val asked = (context.getResources.getConfiguration.uiMode &
          android.content.res.Configuration.UI_MODE_NIGHT_MASK) == android.content.res.Configuration.UI_MODE_NIGHT_YES
        val night = NoticeViewRules.dark(Build.VERSION.SDK_INT, asked)
        def views(press: WidgetTap => PendingIntent): WidgetViews = new WidgetViews(context, 0, night,
          new ComponentName(context, classOf[BackgroundReceiver]), NoticeViewRules.palette(Palette.light, Widgets.light),
          NoticeViewRules.palette(Palette.dark, Widgets.dark), Some(press))
        val drawing = views(pressing)
        // the same, with no presses made, to be measured
        val measuring = views(_ => null)
        def real(open: Boolean)(n: WidgetNode): Option[Double] =
          height(context, measuring.notice(n, open), wide, metrics.density)
        val room = NoticeViewRules.room(Build.VERSION.SDK_INT, String.valueOf(Build.MANUFACTURER),
          context.getResources.getConfiguration.fontScale.toDouble, notice.shownActions.nonEmpty)
        val closed: Option[RemoteViews] = NoticeFit.collapsed(view, points, wide, n => real(open = false)(n))
          .map(n => drawing.notice(n, open = false))
        val opened: Option[RemoteViews] = NoticeFit.expanded(view, points, wide, room, n => real(open = true)(n))
          .map(n => drawing.notice(n, open = true))
        if (closed.isEmpty && opened.isEmpty) false
        else {
          builder.setStyle(new Notification.DecoratedCustomViewStyle())
          closed.foreach(v => builder.setCustomContentView(v))
          opened.foreach(v => builder.setCustomBigContentView(v))
          true
        }
      }
      catch { case t: Throwable =>
        Platform.logError("notice: " + key + " not drawn, its title and body shown", t)
        false
      }
    }

  /** How high `views` is `wide` across, in dp: inflated here as the shade does it, from the same layouts and in the
    * device's own font and text size, on whatever thread posts the notice (nothing of it is ever shown). None where it
    * cannot be, for the estimate (`NoticeFit.height`). */
  private def height(context: Context, views: RemoteViews, wide: Double, density: Float): Option[Double] = try {
    val themed = new ContextThemeWrapper(context, android.R.style.Theme_DeviceDefault)
    val drawn = views.apply(themed, new FrameLayout(themed))
    drawn.measure(View.MeasureSpec.makeMeasureSpec(math.round(wide * density).toInt, View.MeasureSpec.EXACTLY),
      View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED))
    Some(drawn.getMeasuredHeight.toDouble / density)
  }
  catch { case t: Throwable =>
    Platform.log("notice: its view not measured, its height estimated: " + t)
    None
  }

  private def press(context: Context, tag: String, key: String, tap: WidgetTap, n: Int, mark: String): PendingIntent = {
    val does = tap match {
      case WidgetTap.Open(path) => NoticeTap.OpenApp(path)
      case WidgetTap.Action(name, args) => NoticeTap.RunAction(name, args)
    }
    // what it does told too: the notice may be drawn again in place, with another press where this one was
    val said = NoticeButtonRules.said(does, mark)
    OngoingNotices.pending(context, tag, does, OngoingNotices.code(key, firstTap + n, said), None,
      NoticeViewRules.identifier(key, n) + "#" + said, mark)
  }
}
