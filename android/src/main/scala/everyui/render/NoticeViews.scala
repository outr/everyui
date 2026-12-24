package everyui.render

import android.app.{Notification, PendingIntent}
import android.content.{ComponentName, Context}
import android.graphics.drawable.AnimatedVectorDrawable
import android.os.Build
import android.provider.Settings
import android.util.TypedValue
import android.view.{ContextThemeWrapper, View, ViewGroup}
import android.widget.{FrameLayout, RemoteViews}
import everyui.motion.ReduceMotion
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
  * one's counted together. It takes no notification away.
  *
  * What moves in it (`WidgetNode.Animated`, `NoticeView.effect`) is in its layouts, which the shade plays: a part's
  * layoutAnimation runs as the shade first draws the views and never again on the same ones, so not as the shade is
  * opened again. It makes the views anew, and plays them again, as the notice is shown again, and by itself as the
  * device's text size, display size, theme or dark mode changes, or the shade's own process starts again. */
private[render] object NoticeViews {
  /** The request code's part of a view's first tap, past those of the notice's own press and its buttons. */
  private val firstTap = 100

  /** `notice`'s view set on `builder`, its taps under `key` (the notification's tag), their actions for `mark` alone
    * (`OngoingNotices.pending`); whether it was. */
  def set(context: Context, builder: Notification.Builder, notice: Notice, key: String, mark: String): Boolean =
    if (Build.VERSION.SDK_INT < 24) false
    else notice.view.exists { asked =>
      try {
        val view = if (still(context)) NoticeFit.still(asked) else asked
        val metrics = context.getResources.getDisplayMetrics
        val points = (p: Double) =>
          TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, p.toFloat, metrics).toDouble / metrics.density
        val wide = NoticeViewRules.width(context.getResources.getConfiguration.screenWidthDp)
        var taps = 0
        val pressing = (tap: WidgetTap) => {
          taps += 1
          press(context, notice.tag, key, tap, taps, mark)
        }
        val dark = (context.getResources.getConfiguration.uiMode &
          android.content.res.Configuration.UI_MODE_NIGHT_MASK) == android.content.res.Configuration.UI_MODE_NIGHT_YES
        val night = NoticeViewRules.dark(Build.VERSION.SDK_INT, dark)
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
          .map { n =>
            val falls = view.effect.isEmpty || !view.effectOnRows || NoticeFit.onRows(view, n,
              outgrown(context, measuring.notice(n, open = true), wide, metrics.density), points, wide)
            if (!falls) Platform.log("notice: " + key + " shown without its effect, its rows not where that was drawn for")
            drawing.notice(n, open = true, view.effect.filter(_ => falls).flatMap(e => effect(context, e)))
          }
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

  private def still(context: Context): Boolean = NoticeViewRules.still(
    Settings.Global.getFloat(context.getContentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1.0f), ReduceMotion())

  /** The layout of the effect `name`, where it can be drawn: made here first, as one the shade could not make would have
    * the whole notification refused. */
  private def effect(context: Context, name: String): Option[Int] = try {
    val layout = WidgetViews.layout(context, NoticeViewRules.effect(name))
    val picture = context.getDrawable(WidgetViews.drawable(context, name))
    if (!picture.isInstanceOf[AnimatedVectorDrawable]) throw new IllegalStateException("it is no animated vector")
    inflated(context, new RemoteViews(context.getPackageName, layout))
    Some(layout)
  }
  catch { case t: Throwable =>
    Platform.logError("notice: the effect " + name + " not drawn, its view shown without it (everyuiNoticeEffects)", t)
    None
  }

  /** How high `views` is `wide` across, in dp: inflated here as the shade does it, from the same layouts and in the
    * device's own font and text size, on whatever thread posts the notice (nothing of it is ever shown). None where it
    * cannot be, for the estimate (`NoticeFit.height`). */
  private def height(context: Context, views: RemoteViews, wide: Double, density: Float): Option[Double] =
    laid(context, views, wide, density).map(_.getMeasuredHeight.toDouble / density)

  /** Whether a part of `views` with a least height (`WidgetNode.Heightened`) is higher than it, measured as `height` does;
    * None where it cannot be. */
  private def outgrown(context: Context, views: RemoteViews, wide: Double, density: Float): Option[Boolean] =
    laid(context, views, wide, density).map { drawn =>
      val held = Set(WidgetViews.id(context, "everyui_widget_row"), WidgetViews.id(context, "everyui_widget_column"))
      // what went from a column that closes up lies over the rest, and moves none of it
      val ghost = WidgetViews.id(context, "everyui_widget_ghost")
      def over(view: View): Boolean = view match {
        case group: ViewGroup if group.getId != ghost =>
          // a pixel over is the rounding's
          (held(group.getId) && group.getMinimumHeight > 0 && group.getMeasuredHeight > group.getMinimumHeight + 1) ||
            (0 until group.getChildCount).exists(i => over(group.getChildAt(i)))
        case _ => false
      }
      over(drawn)
    }

  // `views` made and measured, `wide` across
  private def laid(context: Context, views: RemoteViews, wide: Double, density: Float): Option[View] = try {
    val drawn = inflated(context, views)
    drawn.measure(View.MeasureSpec.makeMeasureSpec(math.round(wide * density).toInt, View.MeasureSpec.EXACTLY),
      View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED))
    Some(drawn)
  }
  catch { case t: Throwable =>
    Platform.log("notice: its view not measured, its heights estimated: " + t)
    None
  }

  // `views` made as the shade makes them
  private def inflated(context: Context, views: RemoteViews): View = {
    val themed = new ContextThemeWrapper(context, android.R.style.Theme_DeviceDefault)
    views.apply(themed, new FrameLayout(themed))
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
