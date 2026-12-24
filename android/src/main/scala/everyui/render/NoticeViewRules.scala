package everyui.render

import everyui.push.NoticeFit
import everyui.theme.Palette
import everyui.widget.WidgetMotion

/** The plain rules of a notice's own look (`NoticeViews`), apart from Android's classes so that they are checked on the
  * JVM (NoticeViewSpec). */
private[render] object NoticeViewRules {
  /** What Android's frame takes of the screen's width on a phone: the shade's margins, the icon's column at the start
    * (72 dp in Android 16's look) and the notification's own at the end. */
  private val frame = 120.0

  /** The room an opened notification gives its view, in dp, on Android `sdk` of the maker `maker` (Build's), at the
    * person's text size `text` (1 the usual), with `buttons` under it or not.
    *
    * No app can ask it: it is the shade's, another process's. Android's own shade (12, 14, 16 and 17 read: the
    * notification_max_height of SystemUI) makes a notification 358 dp high at the most, times the text size where that
    * is over 1, and its frame takes the line above the view and the row under it of the snooze button (or of the
    * notification's own): 50 and 56 dp, or 60, to Android 15; from 16, 16 dp and 22 sp above and 54 dp below. That is
    * 252 dp on Android 12, the least the documentation promises, and 333 on a Pixel at 120% on 17, where a little over
    * 320 was seen to fit. Google's phones have that shade. Another maker's may not, and nor may an Android not read
    * yet: the 252 promised there.
    *
    * Before Android 12 that shade is 294 dp high at the most (9, 10 and 11 read; 284 in 7), its frame 46 above the view
    * and nothing under it, but a row of 60 where the notification has buttons: 188 are left with them.
    *
    * All of the reckoning is here, read and not measured: a phone found to give another room is corrected here. */
  def room(sdk: Int, maker: String, text: Double, buttons: Boolean): Double =
    if (sdk < 31 && buttons) buttoned
    else if (sdk < 31 || sdk > readTo || !maker.equalsIgnoreCase("Google")) NoticeFit.expandedHeight
    else {
      val size = if (text.isNaN) 1.0 else math.max(1.0, text)
      val frame = if (sdk >= 36) 16.0 + 22.0 * size + 54.0 else if (buttons) 110.0 else 106.0
      math.max(NoticeFit.expandedHeight, 358.0 * size - frame)
    }

  // the room with buttons before Android 12
  private val buttoned = 188.0

  // the last Android whose shade was read (17)
  private val readTo = 37

  /** The width a view has on a screen `screen` dp wide: no wider than the shade is on a tablet, nor narrower than words
    * need. */
  def width(screen: Int): Double = math.max(160.0, math.min(480.0, screen.toDouble) - frame)

  /** Whether Android's ground is the dark one, on Android `sdk` with the device in its dark mode or not (`night`): the
    * shade's notifications have a dark one from Android 10, and are light before it whatever the mode. */
  def dark(sdk: Int, night: Boolean): Boolean = night && sdk >= 29

  /** The colours of a view on Android's ground, which is light or dark as the device is and never the app's: `base`'s
    * (EveryUI's light or dark ones), with the accent and danger of the app's widgets (`own`), made readable there; and
    * a raised ground told from the notification's. */
  def palette(base: Palette, own: Palette): Palette =
    base.copy(accent = own.accent, accentLit = own.accentLit, onAccent = own.onAccent, danger = own.danger,
      raised = base.controlLit, accentText = None, dangerText = None)

  /** The layout (everyui_widget_ and this) that moves what it holds as `motion` does. A column that closes up is an
    * ordinary one, each part that rises in a layout of its own (everyui_widget_notice_close). */
  def moving(motion: WidgetMotion): String = motion match {
    case WidgetMotion.FromStart => "notice_from_start"
    case WidgetMotion.FromEnd => "notice_from_end"
    case WidgetMotion.FromBelow => "notice_from_below"
    case WidgetMotion.Pop => "notice_pop"
    case WidgetMotion.Leave => "notice_leave"
    case WidgetMotion.Close(_, _) => "notice_column"
  }

  /** The layout that plays the effect `name` (`NoticeView.effect`), as sbt-everyui writes it (AndroidEffects). */
  def effect(name: String): String = "everyui_widget_effect_" + name

  /** Whether nothing is to move: the person has turned animations off (the system's animators last `duration` times as
    * long, 0 with them off), or the app asks for less motion itself (`everyui.motion.ReduceMotion`). */
  def still(duration: Float, less: Boolean): Boolean = duration == 0.0f || less

  /** The identifier of tap `n` of the view of the notification `key`: no other's, of any notice. */
  def identifier(key: String, n: Int): String = "everyui.notice.view:" + n.toString + ":" + key
}
