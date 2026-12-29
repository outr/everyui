package everyui.render

import android.app.PendingIntent
import android.content.{ComponentName, Context, Intent}
import android.graphics.{Bitmap, BitmapFactory, Canvas, Paint, Typeface}
import android.os.Build
import android.text.{SpannableString, Spanned}
import android.text.style.StyleSpan
import android.util.TypedValue
import android.view.{Gravity, View}
import android.widget.RemoteViews
import everyui.Color
import everyui.push.NoticeFit
import everyui.theme.{Palette, Tones}
import everyui.widget.{WidgetAlign, WidgetColour, WidgetGround, WidgetMotion, WidgetNode, WidgetPicture, WidgetStep,
  WidgetTap, WidgetText, Widgets}

/** One draw of a widget: its trees (one for each size it is drawn at) as RemoteViews, which the launcher draws in its
  * own process. RemoteViews inflate only the app's own layouts, so a tree is built from a fixed few (res/layout's
  * everyui_widget_*), each nested in the last: a column or a row (one kind within a column, as wide as it, and one
  * within a row), words, a picture, a button, a list, a line, a gap of 4, 8, 12 or 16 points, and the room left. In a row with
  * no `Spacer`, the words with the most of them take the room the rest leave, so a subject is cut short before the
  * time beside it. Colours are the theme's light and dark (`Widgets.light`, `Widgets.dark`): Android 12 and later
  * choose between them as the device's mode changes, and before it they are chosen as the widget is drawn.
  *
  * A tap opens the app at its path (the launch intent, with the path as `Host.path` has it) or sends the action to
  * the widget's receiver, set on a frame of its own around the part tapped (`framed`). A list scrolls from Android 12
  * (RemoteCollectionItems); Android gives its rows one tap between them, the list's template, each part filling in
  * its own tap (`WidgetTap.extras`), so the template is EveryUI's tap activity (`everyui.activity.WidgetTapActivity`),
  * which opens the app at a path or sends an action to the receiver as a tap outside a list does. Before 12 a list is
  * its first rows, unscrolled, their taps their own.
  *
  * A notice's own look (`NoticeViews`) is drawn from the same parts, on the notification's ground (`notice`): in the
  * colours `day` and `night`, each tap what `pressing` makes of it in place of a widget's (null for none: a view made
  * only to be measured). */
final class WidgetViews(context: Context, id: Int, dark: Boolean, receiver: ComponentName,
                        day: Palette = Widgets.light, night: Palette = Widgets.dark,
                        pressing: Option[WidgetTap => PendingIntent] = None) {
  private val density = context.getResources.getDisplayMetrics.density
  // each tap's PendingIntent its own request code, across every size drawn at once: one a size shared with another
  // would carry the other's path
  private var taps = 0
  // the list of the tree being drawn, set on its root: a launcher refuses a collection set anywhere else
  // ("setRemoteAdapter can only be used for AppWidgets", the Pixel launcher on Android 15) and draws only the list's
  // empty words
  private var list: Option[RemoteViews.RemoteCollectionItems] = None
  // what the words of the part being drawn are scaled by: the product of the `Scaled` it is within, held
  private var scale = 1.0
  // whether the words of the part being drawn have a shadow: it is within a `Shadowed`
  private var shadowed = false
  // the frame of a tapped part of a column: a finger's height in an opened notice
  private var frame = "tap"
  // whether the words, buttons, rows and columns are a notice's, whose layouts keep to the little room it has
  private var noticed = false

  /** `node` as a notice's own look, on the notification's ground: `open` once it is opened, where each tapped row of a
    * column is as high as a finger needs. `effect` is the layout of a picture that plays once over it
    * (`NoticeViews.effect`), which takes no room. */
  def notice(node: WidgetNode, open: Boolean, effect: Option[Int] = None): RemoteViews = {
    list = None
    scale = 1.0
    shadowed = false
    frame = if (open) "notice_tap" else "tap"
    noticed = true
    val pressed = WidgetNode.bare(node) match {
      case WidgetNode.Column(_, _, Some(_), None) => true
      case _ => false
    }
    val views = new RemoteViews(context.getPackageName,
      layout(if (effect.nonEmpty) "notice_effect" else if (pressed) "notice_pressed" else "notice"))
    val content = WidgetViews.id(context, "everyui_widget_content")
    views.removeAllViews(content)
    place(views, content, node)
    effect.foreach { drawn =>
      val over = WidgetViews.id(context, "everyui_widget_effect")
      views.removeAllViews(over)
      views.addView(over, new RemoteViews(context.getPackageName, drawn))
    }
    views
  }

  /** `node` on the widget's ground, the whole of it named `name` to a screen reader, the ground `opacity` opaque
    * (`WidgetKind.groundOpacity`). Nothing in it moves (`WidgetNode.Animated`): a launcher draws a widget
    * anew, and shows it again, as it likes. `cell` is a widget of one cell, whose margin is a cell's. */
  def root(node: WidgetNode, name: String, opacity: Double = 1.0, cell: Boolean = false): RemoteViews = {
    val tree = WidgetNode.still(node)
    list = None
    scale = 1.0
    shadowed = false
    noticed = false
    // a root of its own where the whole widget is tapped, so no draw's tap is left on views a later draw reapplies
    // without one (`framed`)
    val tapped = WidgetNode.bare(tree) match {
      case WidgetNode.Column(_, _, Some(_), None) => true
      case _ => false
    }
    val views = new RemoteViews(context.getPackageName,
      layout((if (cell) "base_cell" else "base") + (if (tapped) "_tap" else "")))
    val ground = WidgetViews.id(context, "everyui_widget_ground")
    shade(views, ground, _.surface, WidgetGround.alpha(opacity))
    views.setContentDescription(ground, name)
    val content = WidgetViews.id(context, "everyui_widget_content")
    // emptied first: a launcher reapplies a new draw of the same layout to the views it has, and each part added
    // without it was added beside the last draw's
    views.removeAllViews(content)
    place(views, content, tree)
    // after the parts, so the list it is aimed at is in the tree
    // a list's rows are Android 12's (`items`), and only there is one kept
    if (Build.VERSION.SDK_INT >= 31) list.foreach { items =>
      val at = WidgetViews.id(context, "everyui_widget_list")
      views.setRemoteAdapter(at, items)
      views.setEmptyView(at, WidgetViews.id(context, "everyui_widget_empty"))
      views.setPendingIntentTemplate(at, WidgetViews.relaying(context, receiver, id, (id << 12) | 0xfff))
    }
    views
  }

  // the root's column's parts straight into the content, as a list in it fills what it leaves; through `Scaled`
  private def place(views: RemoteViews, content: Int, node: WidgetNode): Unit = node match {
    case WidgetNode.Column(parts, gap, tap, None) =>
      fill(views, content, parts, gap, inRow = false, filler = -1, inList = false)
      tap.foreach(t => tapOn(views, content, t))
    case WidgetNode.Scaled(by, inner) => scaled(by)(place(views, content, inner))
    case WidgetNode.Shadowed(inner) => shadowing(place(views, content, inner))
    // the tap the root's own, as for one that keeps still
    case WidgetNode.Animated(motion, WidgetNode.Column(parts, gap, tap, None)) =>
      views.addView(content, moving(motion, WidgetNode.Column(parts, gap), inRow = false, fills = false, inList = false))
      tap.foreach(t => tapOn(views, content, t))
    case other => views.addView(content, part(other, inRow = false, fills = false, inList = false))
  }

  /** `draw` with the words' scale multiplied by `by`, the product held (`WidgetNode.scale`), and put back after. */
  private def scaled[T](by: Double)(draw: => T): T = {
    val outer = scale
    scale = WidgetNode.scale(outer * WidgetNode.scale(by))
    try draw finally scale = outer
  }

  /** `draw` with a shadow under its words. */
  private def shadowing[T](draw: => T): T = {
    val outer = shadowed
    shadowed = true
    try draw finally shadowed = outer
  }

  // `step` is the least height of what is drawn, in pixels, or of a `Heightened` where its column has reckoned one
  // (`WidgetStep.of`), and how far a column's top is from where its dp say
  private def part(node: WidgetNode, inRow: Boolean, fills: Boolean, inList: Boolean,
                   step: WidgetStep = WidgetStep()): RemoteViews = node match {
    case WidgetNode.Text(words, style, colour, lines, label) =>
      val kind = if (!inRow) "text" else if (fills) "text_fill" else "text_wrap"
      // a shadow is a layout's: RemoteViews can call no setter for one. A notice has none
      val views = new RemoteViews(context.getPackageName,
        if (shadowed && !noticed) layout(kind + "_shadow") else own(kind))
      val at = WidgetViews.id(context, "everyui_widget_text")
      views.setTextViewText(at, styled(words, style))
      views.setTextViewTextSize(at, TypedValue.COMPLEX_UNIT_SP, (WidgetViews.points(style) * scale).toFloat)
      tint(views, at, "setTextColor", WidgetViews.colour(colour))
      views.setInt(at, "setMaxLines", if (lines <= 0) Int.MaxValue else lines)
      if (label.nonEmpty) views.setContentDescription(at, label)
      views
    case WidgetNode.Picture(source, size, label) =>
      val views = new RemoteViews(context.getPackageName, layout("picture"))
      val at = WidgetViews.id(context, "everyui_widget_picture")
      WidgetViews.bitmap(context, source, pixels(size)).foreach(b => views.setImageViewBitmap(at, b))
      WidgetPicture.core(source) match {
        case _: WidgetPicture.Icon => tint(views, at, "setColorFilter", WidgetViews.colour(WidgetColour.Text))
        // none, whatever the views it is drawn over had
        case _ => views.setInt(at, "setColorFilter", 0)
      }
      if (label.nonEmpty) views.setContentDescription(at, label)
      views
    case WidgetNode.Row(every, gap, tap, ground, align) =>
      val parts = WidgetNode.beside(every)
      // within a row, as wide as its parts, or sharing the row's width where it has room to fill (a `Spacer`, a
      // column or such a row); on a card or in a tap's frame, which then take that width, it fills them
      val room = if (!inRow) "" else if (WidgetNode.stretches(parts)) "fill" else "wrap"
      val boxed = ground.nonEmpty || tap.nonEmpty
      val views = new RemoteViews(context.getPackageName,
        own(if (room == "wrap") "row_wrap" else if (room == "fill" && !boxed) "row_fill" else "row"))
      val at = WidgetViews.id(context, "everyui_widget_row")
      aligned(views, at, align)
      heightened(views, at, step.least)
      val lead = if (noticed) NoticeFit.leading(parts) else 0
      if (lead > 0) led(views, at, parts, lead, gap, align, inList)
      else fill(views, at, parts, gap, inRow = true, WidgetViews.filler(parts), inList)
      boxedUp(views, at, tap, ground, inList, room)
    case WidgetNode.Column(parts, gap, tap, ground) =>
      // within a row it shares the row's width; on a card or in a tap's frame, which then share it, it fills them
      val room = if (inRow) "fill" else ""
      val boxed = ground.nonEmpty || tap.nonEmpty
      val views = new RemoteViews(context.getPackageName, own(if (inRow && !boxed) "column_fill" else "column"))
      val at = WidgetViews.id(context, "everyui_widget_column")
      heightened(views, at, step.least)
      // its parts in the middle of a least height, which only a column with none begins at its top
      if (!noticed || step.least > 0)
        views.setInt(at, "setGravity", if (step.least > 0) Gravity.CENTER_VERTICAL else Gravity.TOP)
      fill(views, at, parts, gap, inRow = false, filler = -1, inList,
        if (step.least > 0 || tap.nonEmpty || ground.nonEmpty) 0.0 else step.off)
      boxedUp(views, at, tap, ground, inList, room)
    case WidgetNode.Button(label, icon, tap) =>
      val views = new RemoteViews(context.getPackageName, own("button"))
      tint(views, WidgetViews.id(context, "everyui_widget_button_ground"), "setColorFilter", _.accent)
      val words = WidgetViews.id(context, "everyui_widget_button_label")
      views.setTextViewText(words, label)
      tint(views, words, "setTextColor", _.onAccent)
      icon.filter(_.nonEmpty).foreach { i =>
        val at = WidgetViews.id(context, "everyui_widget_button_icon")
        WidgetViews.bitmap(context, WidgetPicture.Icon(i), pixels(18.0)).foreach(b => views.setImageViewBitmap(at, b))
        views.setViewVisibility(at, View.VISIBLE)
        tint(views, at, "setColorFilter", _.onAccent)
      }
      // and none where it has none, whatever the views it is drawn over had
      if (icon.forall(_.isEmpty))
        views.setViewVisibility(WidgetViews.id(context, "everyui_widget_button_icon"), View.GONE)
      val button = WidgetViews.id(context, "everyui_widget_button")
      views.setContentDescription(button, label)
      if (inList) framed(views, tap, "tap_wrap", inList)
      else {
        tapOn(views, button, tap)
        views
      }
    case WidgetNode.Items(rows, empty) => items(rows, empty)
    case WidgetNode.Spacer => new RemoteViews(context.getPackageName, layout("spacer"))
    case WidgetNode.Divider =>
      val views = new RemoteViews(context.getPackageName, layout("divider"))
      shade(views, WidgetViews.id(context, "everyui_widget_divider"), _.muted, WidgetGround.alpha(WidgetViews.faint))
      views
    case WidgetNode.Heightened(_, inner) =>
      val tall = WidgetStep.tall(node)
      // as its column reckoned it, or by itself
      val least = if (step.least > 0) step.least else if (tall > 0.0) pixels(tall) else 0
      WidgetNode.core(inner) match {
        // as high as its column leaves it
        case _: WidgetNode.Items => part(inner, inRow, fills, inList)
        case _ => part(if (least == 0 || WidgetNode.heightens(inner)) inner else boxed(inner, inRow, fills), inRow, fills,
          inList, step.copy(least = least))
      }
    case WidgetNode.Scaled(by, inner) => scaled(by)(part(inner, inRow, fills, inList, step))
    case WidgetNode.Shadowed(inner) => shadowing(part(inner, inRow, fills, inList, step))
    case WidgetNode.Animated(motion, inner) => moving(motion, inner, inRow, fills, inList, step)
  }

  // `node` in the row or column that has its least height for it, as wide as it would be, a row's tap and card on that
  private def boxed(node: WidgetNode, inRow: Boolean, fills: Boolean): WidgetNode = {
    val (inner, tap, ground) = node match {
      case row: WidgetNode.Row => (row.copy(tap = None, ground = None), row.tap, row.ground)
      case other => (other, None, None)
    }
    if (inRow && !fills && !WidgetNode.stretches(Vector(node))) WidgetNode.Row(Vector(inner), 0.0, tap, ground)
    else WidgetNode.Column(Vector(inner), 0.0, tap, ground)
  }

  /** The row or column at `at` at least `least` pixels high, its padding in them. View.setMinimumHeight is among what
    * RemoteViews may call on every Android a notice is drawn on (24 and later), where a layout's own height is only from
    * 31. Said by every draw of a widget, with a least height or not: a later one may be drawn on its views. */
  private def heightened(views: RemoteViews, at: Int, least: Int): Unit =
    if (!noticed || least > 0) views.setInt(at, "setMinimumHeight", least)

  /** `node` moving as it is first drawn (a notice's, as `NoticeFit.drawn` leaves it): held by a layout that moves what is
    * in it (its layoutAnimation), as RemoteViews can choose a layout but set no animation. Android draws a notice shown
    * again on views made anew, so it plays at each drawing that has it, once. */
  private def moving(motion: WidgetMotion, node: WidgetNode, inRow: Boolean, fills: Boolean, inList: Boolean,
                     step: WidgetStep = WidgetStep()): RemoteViews =
    node match {
      case WidgetNode.Column(parts, gap, tap, ground) if WidgetMotion.parted(motion) =>
        // its parts move within its width, its height, its card and its tap's frame, which keep still
        if (inRow || tap.nonEmpty || ground.nonEmpty || step.least > 0)
          part(WidgetNode.Column(Vector(WidgetNode.Animated(motion, WidgetNode.Column(parts, gap))), 0.0, tap, ground),
            inRow, fills, inList, step)
        else parting(motion, parts, gap, inList, step.off)
      case _ =>
        val shares = inRow && (fills || WidgetNode.stretches(Vector(node)))
        val frame = new RemoteViews(context.getPackageName, layout(NoticeViewRules.moving(motion)))
        frame.addView(WidgetViews.id(context, "everyui_widget_column"),
          part(node, inRow = inRow && !shares, fills = false, inList, step))
        if (!inRow) frame
        else {
          // as wide in its row as it would be without
          val views = new RemoteViews(context.getPackageName, layout(if (shares) "notice_column_fill" else "notice_row_wrap"))
          views.addView(WidgetViews.id(context, if (shares) "everyui_widget_column" else "everyui_widget_row"), frame)
          views
        }
    }

  /** A column whose `parts` move each by itself, the gap above one moving with it, so that they start evenly. */
  private def parting(motion: WidgetMotion, parts: Vector[WidgetNode], gap: Double, inList: Boolean,
                      off: Double): RemoteViews = {
    val views = new RemoteViews(context.getPackageName, layout(NoticeViewRules.moving(motion)))
    val column = WidgetViews.id(context, "everyui_widget_column")
    val steps = WidgetStep.of(parts, gap, density.toDouble, off)
    parts.zipWithIndex.foreach { (p, i) =>
      val above = if (WidgetStep.apart(parts, i)) gap else 0.0
      val row = under(above, part(p, inRow = false, fills = false, inList, steps(i)))
      views.addView(column, motion match {
        case WidgetMotion.Close(at, ghost) if at >= 0 && i >= at =>
          val closing = new RemoteViews(context.getPackageName, layout("notice_close"))
          closing.addView(WidgetViews.id(context, "everyui_widget_rising"), row)
          if (i == at) closing.addView(WidgetViews.id(context, "everyui_widget_ghost"),
            under(above, part(ghost, inRow = false, fills = false, inList)))
          closing
        case _ => row
      })
    }
    views
  }

  // `inner` with `gap` above it, as one
  private def under(gap: Double, inner: RemoteViews): RemoteViews =
    if (WidgetViews.gap(gap).isEmpty) inner
    else {
      val views = new RemoteViews(context.getPackageName, layout("notice_column"))
      val at = WidgetViews.id(context, "everyui_widget_column")
      between(views, at, gap)
      views.addView(at, inner)
      views
    }

  /** `inner` (whose row or column is `at`) on a card of the `kind` layout: its ground under it, of the shape with the
    * nearest radius, tinted and as opaque as `ground` says, and `ground.padding` around the parts (the row's
    * own padding). A tap's frame around the card covers the whole of it. */
  private def card(inner: RemoteViews, at: Int, ground: WidgetGround, kind: String): RemoteViews = {
    val views = new RemoteViews(context.getPackageName, layout(kind))
    val under = WidgetViews.id(context, "everyui_widget_card_ground")
    views.setImageViewResource(under, WidgetViews.drawable(context, "everyui_widget_card_" +
      WidgetGround.radius(ground.radius).toString))
    val pick = (p: Palette) => ground.exact.getOrElse(WidgetViews.colour(ground.colour)(p))
    shade(views, under, pick, ground.alpha)
    val rise = if (ground.rise > 0.0) pixels(ground.rise) else 0
    val side = if (ground.side > 0.0) pixels(ground.side) else 0
    inner.setViewPadding(at, side, rise, side, rise)
    val content = WidgetViews.id(context, "everyui_widget_card_content")
    views.removeAllViews(content)
    views.addView(content, inner)
    views
  }

  /** A white shape's ImageView at `at` tinted to `pick` (opaque: the tint is drawn over the shape, and keeps none of
    * a colour's alpha) and then drawn `alpha` opaque, which keeps the shape's rounded corners. */
  private def shade(views: RemoteViews, at: Int, pick: Palette => Color, alpha: Int): Unit = {
    tint(views, at, "setColorFilter", p => pick(p).withAlpha(1.0))
    views.setInt(at, "setImageAlpha", alpha)
  }

  // a row's parts level by their middles or by their tops, said by every draw: a later one may be drawn on its views
  private def aligned(views: RemoteViews, row: Int, align: WidgetAlign): Unit = {
    views.setInt(row, "setGravity", if (align == WidgetAlign.Top) Gravity.TOP else Gravity.CENTER_VERTICAL)
    // words beside words have their first lines' feet level otherwise, not their tops
    views.setBoolean(row, "setBaselineAligned", align != WidgetAlign.Top)
  }

  /** A notice's row whose first `lead` parts stand together before its `Spacer` (`NoticeFit.leading`): they have the
    * room the parts after it leave, so long words among them are cut short rather than push the others out. */
  private def led(views: RemoteViews, row: Int, parts: Vector[WidgetNode], lead: Int, gap: Double, align: WidgetAlign,
                  inList: Boolean): Unit = {
    views.removeAllViews(row)
    val frame = new RemoteViews(context.getPackageName, layout("notice_row_lead"))
    val first = parts.take(lead)
    aligned(frame, row, align)
    fill(frame, row, first, gap, inRow = true, WidgetViews.filler(first), inList)
    views.addView(row, frame)
    val after = parts.drop(lead + 1)
    if (after.nonEmpty) between(views, row, gap)
    add(views, row, after, gap, inRow = true, filler = -1, inList)
  }

  /** `parts` into `container`, `gap` apart, the one at `filler` taking the room left; `off` as a `WidgetStep`'s, a
    * column's. */
  private def fill(views: RemoteViews, container: Int, parts: Vector[WidgetNode], gap: Double, inRow: Boolean,
                   filler: Int, inList: Boolean, off: Double = 0.0): Unit = {
    views.removeAllViews(container)
    add(views, container, parts, gap, inRow, filler, inList, off)
  }

  private def between(views: RemoteViews, container: Int, gap: Double): Unit =
    WidgetViews.gap(gap).foreach(g => views.addView(container,
      new RemoteViews(context.getPackageName, layout("gap_" + g.toString))))

  private def add(views: RemoteViews, container: Int, parts: Vector[WidgetNode], gap: Double, inRow: Boolean,
                  filler: Int, inList: Boolean, off: Double = 0.0): Unit = {
    val steps = if (inRow) Vector.empty else WidgetStep.of(parts, gap, density.toDouble, off)
    parts.zipWithIndex.foreach { (p, i) =>
      if (WidgetStep.apart(parts, i)) between(views, container, gap)
      views.addView(container, part(p, inRow, i == filler, inList, if (inRow) WidgetStep() else steps(i)))
    }
  }

  private def items(rows: Vector[WidgetNode], empty: String): RemoteViews =
    if (Build.VERSION.SDK_INT >= 31) {
      val views = new RemoteViews(context.getPackageName, layout("items"))
      val none = WidgetViews.id(context, "everyui_widget_empty")
      val made = new RemoteViews.RemoteCollectionItems.Builder()
      rows.zipWithIndex.foreach { (row, i) =>
        // each row with room under it, in a column of its own: every item the one layout
        val item = new RemoteViews(context.getPackageName, layout("column"))
        val at = WidgetViews.id(context, "everyui_widget_column")
        item.removeAllViews(at)
        item.addView(at, part(row, inRow = false, fills = false, inList = true))
        item.addView(at, new RemoteViews(context.getPackageName, layout("gap_8")))
        made.addItem(i.toLong, item)
      }
      made.setViewTypeCount(1)
      // the tree's one list: its rows, its template and its empty words' place are set on the root (`root`)
      if (list.isEmpty) list = Some(made.build())
      else Platform.log("widget: a second list in one widget is drawn empty")
      views.setTextViewText(none, empty)
      views.setTextViewTextSize(none, TypedValue.COMPLEX_UNIT_SP, (WidgetViews.points(WidgetText.Body) * scale).toFloat)
      tint(views, none, "setTextColor", WidgetViews.colour(WidgetColour.Muted))
      views
    }
    else {
      val views = new RemoteViews(context.getPackageName, layout("rows"))
      val at = WidgetViews.id(context, "everyui_widget_rows")
      val shown = if (rows.isEmpty) Vector(WidgetNode.Text(empty, colour = WidgetColour.Muted, lines = 2))
        else rows.take(WidgetViews.firstRows)
      fill(views, at, shown, 8.0, inRow = false, filler = -1, inList = false)
      views
    }

  /** A row or a column (`inner`, whose container is `at`) on its card, if it has one, and in a frame carrying its tap,
    * if it has one, `room` the way it sits in a row ("wrap", "fill", or "" in a column), the card filling the frame.
    * A tap is only ever set on a frame's content (`framed`), never on a row or a column. */
  private def boxedUp(inner: RemoteViews, at: Int, tap: Option[WidgetTap], ground: Option[WidgetGround],
                      inList: Boolean, room: String): RemoteViews = {
    val carded = ground.fold(inner) { g =>
      val kind = if (room.isEmpty || tap.nonEmpty && room == "fill") "card" else "card_" + room
      card(inner, at, g, kind)
    }
    tap.fold(carded)(t => framed(carded, t, if (room.isEmpty) frame else "tap_" + room, inList))
  }

  /** `inner` in a frame of the `kind` layout whose content carries `tap`: a PendingIntent of its own, or in a list's
    * row filled into the list's template.
    *
    * A launcher reapplies a new draw to the views it has where their layouts are the same (a resize, a redraw, the
    * app updated), each view keeping a tap it was given until a draw gives it another: a row or a column that had a
    * tap kept it when a later draw gave it none, so a tick beside a row that once opened the app opened it, and the
    * widget's margin kept a compact size's open tap once it was drawn larger. So taps are set only on views of layouts
    * that always have one, these frames (and the root's content in `base_tap`), and each draw sets every one of them
    * afresh. In a list a tap set on the first view of a part's own RemoteViews is heard only as the whole row's (the
    * list's item click, which takes the outermost part's), and a frame's content is not. */
  private def framed(inner: RemoteViews, tap: WidgetTap, kind: String, inList: Boolean): RemoteViews = {
    val views = new RemoteViews(context.getPackageName, layout(kind))
    val at = WidgetViews.id(context, "everyui_widget_tap")
    views.removeAllViews(at)
    views.addView(at, inner)
    if (inList) fillIn(views, at, tap) else tapOn(views, at, tap)
    views
  }

  // a tap in a list's row: its words (`WidgetTap.extras`), merged into the list's template as it is tapped
  private def fillIn(views: RemoteViews, at: Int, tap: WidgetTap): Unit = {
    val fill = new Intent
    WidgetTap.extras(tap).foreach((k, v) => fill.putExtra(k, v))
    views.setOnClickFillInIntent(at, fill)
  }

  // a tap outside a list: a PendingIntent of its own
  private def tapOn(views: RemoteViews, at: Int, tap: WidgetTap): Unit = pressing match {
    case Some(press) => Option(press(tap)).foreach(p => views.setOnClickPendingIntent(at, p))
    case None => tap match {
      case WidgetTap.Open(path) =>
        views.setOnClickPendingIntent(at, WidgetViews.opening(context, path, code()))
      case WidgetTap.Action(name, args) =>
        views.setOnClickPendingIntent(at, WidgetViews.acting(context, receiver, id, name, args, code()))
    }
  }

  private def code(): Int = {
    taps += 1
    (id << 12) | (taps % 0xfff)
  }

  /** A colour set on `at` by `method`: the light and the dark one from Android 12, the one in use before. */
  private def tint(views: RemoteViews, at: Int, method: String, pick: Palette => Color): Unit =
    if (Build.VERSION.SDK_INT >= 31)
      views.setColorInt(at, method, WidgetViews.argb(pick(day)), WidgetViews.argb(pick(night)))
    else views.setInt(at, method, WidgetViews.argb(pick(if (dark) night else day)))

  private def styled(words: String, style: WidgetText): CharSequence =
    if (style != WidgetText.Title && style != WidgetText.Count) words
    else {
      val bold = new SpannableString(words)
      bold.setSpan(new StyleSpan(Typeface.BOLD), 0, words.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
      bold
    }

  private def pixels(points: Double): Int = math.max(1, math.round(points * density).toInt)

  private def layout(name: String): Int = WidgetViews.layout(context, "everyui_widget_" + name)

  // a layout that a notice has one of its own of (words with no font padding, and what holds them)
  private def own(name: String): Int = layout(if (noticed) "notice_" + name else name)
}

object WidgetViews {
  /** How many of a list's rows are shown before Android 12, where it does not scroll. */
  val firstRows: Int = 8
  /** How opaque a divider is, in the muted words' colour. */
  val faint: Double = 0.3

  private val resources = new java.util.concurrent.ConcurrentHashMap[String, Integer]
  @volatile private var iconFace: Typeface = null

  /** The widgets' pictures let go, as memory is short (`Host.dropCaches`): a redraw decodes them again. */
  def forget(): Unit = LauncherPictures.forget()

  def points(style: WidgetText): Double = WidgetText.points(style)

  def colour(role: WidgetColour)(p: Palette): Color = role match {
    case WidgetColour.Text => p.text
    case WidgetColour.Muted => p.muted
    case WidgetColour.Accent => p.accentText.getOrElse(Tones.readable(p.accent, p))
    case WidgetColour.Danger => p.dangerText.getOrElse(Tones.readable(p.danger, p))
    case WidgetColour.OnAccent => p.onAccent
    case WidgetColour.Surface => p.surface
    case WidgetColour.Raised => p.raised
    case WidgetColour.Exact(c) => c
  }

  def argb(c: Color): Int = android.graphics.Color.argb(c.alphaInt, c.redInt, c.greenInt, c.blueInt)

  /** The gap layout nearest `points`, or none under 2. */
  def gap(points: Double): Option[Int] =
    Some(WidgetStep.gap(points).toInt).filter(_ > 0)

  /** Which of a row's parts takes the room the others leave: none where it has a `Spacer`, a column or a row that
    * has either (which share the row's width already, `WidgetNode.stretches`), and otherwise the words with the most
    * of them. -1 for none. */
  def filler(all: Vector[WidgetNode]): Int = {
    val parts = all.map(WidgetNode.core)
    if (WidgetNode.stretches(all)) -1
    else {
      val words = parts.zipWithIndex.collect { case (t: WidgetNode.Text, i) => (t.words.length, i) }
      if (words.isEmpty) -1 else words.maxBy(_._1)._2
    }
  }


  def layout(context: Context, name: String): Int = resource(context, name, "layout")
  def id(context: Context, name: String): Int = resource(context, name, "id")
  def drawable(context: Context, name: String): Int = resource(context, name, "drawable")

  private def resource(context: Context, name: String, kind: String): Int = {
    val key = kind + "/" + name
    val known = resources.get(key)
    if (known != null) known.intValue
    else {
      val found = context.getResources.getIdentifier(name, kind, context.getPackageName)
      if (found == 0) throw new IllegalStateException("no " + key + " in the app's resources")
      resources.put(key, Integer.valueOf(found))
      found
    }
  }

  /** The app opened at `path`. */
  def opening(context: Context, path: String, code: Int): PendingIntent =
    PendingIntent.getActivity(context, code, launching(context, path),
      PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT)

  /** The app's launch at `path`, as a widget's open tap has it (`WidgetAccess.tapped`, `Host.path`). */
  def launching(context: Context, path: String): Intent =
    LaunchSeal.seal(context, Option(context.getPackageManager.getLaunchIntentForPackage(context.getPackageName))
      .getOrElse(new Intent(Intent.ACTION_MAIN).setPackage(context.getPackageName))
      .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP)
      .putExtra(WidgetAccess.openedExtra, true)
      .putExtra(WidgetTap.pathKey, path))

  /** A list's one template, for widget `id` drawn by `receiver`: EveryUI's tap activity, each row's part filling in
    * its tap. An activity, as the launcher starts it in the foreground and it may open the app from there; a
    * broadcast's receiver may not start one from the background (Android 10 on) unless the launcher lends it its
    * allowance (an option of the sender's from Android 14), which a launcher need not do. Mutable, so the fill-in's
    * extras are merged into it. */
  def relaying(context: Context, receiver: ComponentName, id: Int, code: Int): PendingIntent = {
    val intent = new Intent(context, classOf[everyui.activity.WidgetTapActivity])
      .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_NO_ANIMATION |
        Intent.FLAG_ACTIVITY_EXCLUDE_FROM_RECENTS)
      .putExtra(android.appwidget.AppWidgetManager.EXTRA_APPWIDGET_ID, id)
      .putExtra(WidgetAccess.receiverExtra, receiver.flattenToString)
    PendingIntent.getActivity(context, code, intent, PendingIntent.FLAG_MUTABLE | PendingIntent.FLAG_UPDATE_CURRENT)
  }

  /** The action `name` sent to the widget's receiver, for widget `id`. */
  def acting(context: Context, receiver: ComponentName, id: Int, name: String, args: Map[String, String],
             code: Int): PendingIntent =
    PendingIntent.getBroadcast(context, code, action(receiver, id, name, args),
      PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT)

  /** What the launcher sends as it puts a widget the app asked for on the home screen (`WidgetAccess.pin`), to its
    * `receiver`, `setup` with it as words (`WidgetAccess.pinned`). Mutable, as the launcher fills in the new widget's id,
    * which is all it can add: the intent names its receiver, not open to other apps, and an extra already in it is not
    * replaced. Heard once, and an address of its own keeps each apart from those asked for before it. */
  def pinning(context: Context, receiver: ComponentName, setup: String): PendingIntent =
    PendingIntent.getBroadcast(context, 0, new Intent(WidgetAccess.pinnedIntent).setComponent(receiver)
      .setData(android.net.Uri.parse("everyui-widget:" + java.util.UUID.randomUUID.toString))
      .putExtra(WidgetAccess.setupExtra, setup), PendingIntent.FLAG_MUTABLE | PendingIntent.FLAG_ONE_SHOT)

  /** The broadcast that runs action `name` with `args` for widget `id`, to its `receiver` (`WidgetAccess.act`). */
  def action(receiver: ComponentName, id: Int, name: String, args: Map[String, String]): Intent = {
    val bundle = new android.os.Bundle
    args.foreach((k, v) => bundle.putString(k, v))
    new Intent(WidgetAccess.actionIntent).setComponent(receiver)
      .putExtra(android.appwidget.AppWidgetManager.EXTRA_APPWIDGET_ID, id)
      .putExtra(WidgetAccess.actionExtra, name)
      .putExtra(WidgetAccess.argsExtra, bundle)
  }

  /** A picture `pixels` square (or within it, its shape kept): an icon drawn white, to be tinted, from the bundled
    * face; a name's letter on its colour; one of the app's assets; one fetched (off the thread that draws, as every
    * widget's draw is) or given whole; or any of them filling a circle (`LauncherPictures`). */
  def bitmap(context: Context, source: WidgetPicture, pixels: Int): Option[Bitmap] =
    try source match {
      case WidgetPicture.Icon(icon) => Some(glyph(context, icon.glyph, pixels))
      case WidgetPicture.Disc(icon, colour) => NoticeIcon.disc(context, icon, colour, pixels)
      case letter: WidgetPicture.Letter => NoticeIcon.lettered(letter, pixels, round = false)
      case WidgetPicture.Asset(path) =>
        val in = context.getAssets.open(path)
        try Option(BitmapFactory.decodeStream(in)).map(b => within(b, pixels)) finally in.close()
      case _: WidgetPicture.Url | _: WidgetPicture.Data => LauncherPictures.fitted(context, source, pixels)
      case _: WidgetPicture.Round => LauncherPictures.square(context, source, pixels)
    }
    catch {
      case t: Throwable =>
        Platform.logError("widget: no picture for " + source.toString.take(200), t)
        None
    }

  private def glyph(context: Context, glyph: String, pixels: Int): Bitmap = {
    if (iconFace == null) iconFace = Typeface.createFromAsset(context.getAssets, "fonts/MaterialIcons-Regular.ttf")
    val bitmap = Bitmap.createBitmap(pixels, pixels, Bitmap.Config.ARGB_8888)
    val paint = new Paint(Paint.ANTI_ALIAS_FLAG)
    paint.setTypeface(iconFace)
    paint.setColor(android.graphics.Color.WHITE)
    paint.setTextSize(pixels.toFloat)
    paint.setTextAlign(Paint.Align.CENTER)
    val metrics = paint.getFontMetrics
    new Canvas(bitmap).drawText(glyph, pixels / 2f, pixels / 2f - (metrics.ascent + metrics.descent) / 2f, paint)
    bitmap
  }

  private[render] def within(b: Bitmap, pixels: Int): Bitmap = {
    val scale = math.min(pixels.toDouble / b.getWidth, pixels.toDouble / b.getHeight)
    if (scale >= 1.0) b
    else Bitmap.createScaledBitmap(b, math.max(1, (b.getWidth * scale).toInt), math.max(1, (b.getHeight * scale).toInt),
      true)
  }
}
