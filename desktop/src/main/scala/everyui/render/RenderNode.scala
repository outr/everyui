package everyui.render

import javafx.animation.AnimationTimer
import javafx.geometry.{NodeOrientation, Pos, VPos}
import javafx.scene.image.{Image, ImageView}
import javafx.beans.value.{ChangeListener, ObservableValue}
import javafx.scene.control.{PasswordField, TextArea, TextField, TextInputControl}
import javafx.scene.input.{Clipboard, ClipboardContent, KeyCode, KeyEvent, MouseButton, MouseEvent, ScrollEvent}
import javafx.scene.shape.{Rectangle, StrokeLineJoin, StrokeType}
import javafx.scene.layout.{Background, BackgroundFill, Border, BorderStroke, BorderStrokeStyle, BorderWidths, CornerRadii, Pane, Region}
import javafx.scene.paint.{Color, CycleMethod, LinearGradient, Paint, Stop}
import javafx.scene.text.{Font, FontSmoothingType, Text, TextAlignment}
import javafx.scene.{Node, Scene}
import everyui.file.HeldBytes
import everyui.font.{Face, Faces}
import everyui.PlatformKind
import everyui.draw.VectorArt
import everyui.image.{DataAddress, SvgImage}
import everyui.log.LoggedAddress
import everyui.event.PointerKind

import java.io.File
import scala.collection.mutable

/** **The one invention.** The abstract render node, JavaFX edition: a node in JavaFX's retained scene graph — a
  * `Text`, an `ImageView`, or a `Pane` holding other nodes.
  *
  * Signature-for-signature the same as its DOM, SceneGraph and Android twins. Units are JavaFX's pixels, which the OS
  * scales on a HiDPI display as a browser scales CSS pixels. A `Pane` never moves its children, so each node is placed
  * absolutely by its layout position, as on the other backends.
  */
class RenderNode(val fx: Node) {
  private var left: Double = 0.0
  private var top: Double = 0.0
  private var rotation: Double = 0.0
  private var explicitWidth: Double = -1.0
  private var explicitHeight: Double = -1.0
  private var face: Face = Faces.OpenSansRegular
  private var fontSize: Double = 32.0
  private var wrapping: Boolean = false
  // where words with no width of their own wrap, kept to their box (setTextLimit); 0 for nowhere
  private var wrapLimit: Double = 0.0
  private var textColor: String = "#1c1b1f"
  private var align: String = "start"
  // which way its words run (`setTextDirection`): "" the window's, "auto" their own, "ltr" or "rtl"
  private var textDirection: String = ""
  // what a video or an audio node plays (`Nodes.video`, `Nodes.audio`)
  private[render] var media: Option[DesktopMedia] = None

  def getText(): String = fx match {
    case t: Text => RtlText.words(t)
    case f: RichFlow => f.text
    case _ => ""
  }

  def setText(text: String): Unit = if (Hop.needed(this)) Hop(() => setText(text)) else fx match {
    case t: Text =>
      RtlText.lay(t, text)
      if (textDirection == "auto") applyAlign()
      TextSelection.touched(t)
    case _ => ()
  }

  def getX(): Double = left
  def setX(x: Double): Unit = if (Hop.needed(this)) Hop(() => setX(x)) else {
    left = x
    fx.setLayoutX(x)
  }

  def getY(): Double = top
  def setY(y: Double): Unit = if (Hop.needed(this)) Hop(() => setY(y)) else {
    top = y
    placeY()
  }

  /** Radians, clockwise, about the node's own centre — JavaFX's `rotate` is degrees, clockwise, about the centre of
    * the node's layout bounds. */
  def getRotation(): Double = rotation
  def setRotation(radians: Double): Unit = if (Hop.needed(this)) Hop(() => setRotation(radians)) else {
    rotation = radians
    fx.setRotate(math.toDegrees(radians))
  }

  /** Drawn larger or smaller about its own centre, which is what JavaFX scales about. */
  def setScale(factor: Double): Unit = if (Hop.needed(this)) Hop(() => setScale(factor)) else {
    ownScale = factor
    fx.setScaleX(factor)
    fx.setScaleY(factor)
  }

  def setFontSize(size: Double): Unit = if (Hop.needed(this)) Hop(() => setFontSize(size)) else fx match {
    case f: RichFlow =>
      fontSize = size
      f.setSize(size)
    case t: Text =>
      fontSize = size
      t.setFont(new Font(t.getFont.getName, size))
      placeY()
    case f: TextInputControl =>
      fontSize = size
      f.setFont(new Font(f.getFont.getName, size))
    case _ => ()
  }

  /** `"#rrggbb"`. */
  def setColor(hex: String): Unit = if (Hop.needed(this)) Hop(() => setColor(hex)) else fx match {
    case f: RichFlow => f.setColour(hex)
    case t: Text => t.setFill(Color.web(hex))
    case f: TextInputControl =>
      textColor = hex
      f.setStyle(RenderNode.fieldStyle(hex))
    case _ => ()
  }

  /** A bundled face (`assets/fonts/`): family, CSS weight, size in pixels. */
  def setFont(family: String, weight: Int, size: Double): Unit = if (Hop.needed(this)) Hop(() => setFont(family, weight, size)) else fx match {
    case f: RichFlow =>
      face = Faces(family, weight)
      fontSize = size
      f.setBase(family, weight, size)
    case t: Text =>
      face = Faces(family, weight)
      fontSize = size
      fontFamily = family
      fontWeight = weight
      t.setFont(
        if (italic) RichFlow.font(family, weight, true, size)
        else if (family.nonEmpty) Host.font(face, size)
        else FontWeights("System", weight, false, size)
      )
      Oblique(t, italic)
      placeY()
    case f: TextInputControl =>
      face = Faces(family, weight)
      fontSize = size
      fontFamily = family
      fontWeight = weight
      f.setFont(if (italic) RichFlow.font(family, weight, true, size)
        else if (family.nonEmpty) Host.font(face, size) else FontWeights("System", weight, false, size))
    case _ => ()
  }

  /** The laid-out size in pixels. Text is measured with its real font (its advance width) and is one shared line
    * (everyui.font.Face) tall. */
  /** Always: a node here is measured where it is, in the page or not (only the web's are measured in batches). */
  def onPage: Boolean = true

  def getWidth(): Double =
    if (explicitWidth >= 0.0) explicitWidth
    else fx match {
      case t: Text => t.getLayoutBounds.getWidth + LetterSpacing.width(letterSpacing, t.getText)
      case f: RichFlow => f.across() + LetterSpacing.width(letterSpacing, runs)
      case _ => 0.0
    }

  /** How wide the words are whole, on their lines, whatever width the node is given. */
  def textWidth(): Double = fx match {
    case t: Text => t.getLayoutBounds.getWidth + LetterSpacing.width(letterSpacing, t.getText)
    case f: RichFlow => f.across() + LetterSpacing.width(letterSpacing, runs)
    case _ => 0.0
  }

  /** Its width and height, read together (the web reads a node out of the page once for both). */
  def getSize(): (Double, Double) = (getWidth(), getHeight())
  def getHeight(): Double =
    if (explicitHeight >= 0.0) explicitHeight
    else fx match {
      case t: Text => if (wrapping) math.ceil(t.getLayoutBounds.getHeight) else face.lineHeight(fontSize)
      case f: RichFlow => f.down(if (wrapping && explicitWidth > 0.0) explicitWidth else -1.0)
      case _ => 0.0
    }

  def append(child: RenderNode): Unit = if (Hop.needed(this, child)) Hop.joining(child, () => append(child)) else fx match {
    case p: Pane => p.getChildren.add(child.fx)
    case _ => ()
  }

  def insert(child: RenderNode, index: Int): Unit =
    if (Hop.needed(this, child)) Hop.joining(child, () => insert(child, index)) else fx match {
    case p: Pane =>
      p.getChildren.remove(child.fx)
      p.getChildren.add(math.max(0, math.min(index, p.getChildren.size)), child.fx)
    case _ => ()
  }

  /** Detach from the parent, if attached. */
  def remove(): Unit = if (Hop.needed(this)) Hop(() => remove()) else fx.getParent match {
    case p: Pane => p.getChildren.remove(fx)
    case _ => ()
  }

  /** Done with for good (`Component.dispose`): nothing to let go here, a node no longer held being the collector's. */
  def dispose(): Unit = ()

  def setWidth(width: Double): Unit = if (Hop.needed(this)) Hop(() => setWidth(width)) else {
    explicitWidth = width
    fx match {
      case r: Region =>
        r.setMinWidth(width)
        r.setPrefWidth(width)
        r.setMaxWidth(width)
      case _: Text => applyAlign()
      case i: ImageView =>
        i.setFitWidth(width)
        roundPicture()
        sharpen(i)
      case _ => ()
    }
  }

  def setHeight(height: Double): Unit = if (Hop.needed(this)) Hop(() => setHeight(height)) else {
    explicitHeight = height
    fx match {
      case r: Region =>
        r.setMinHeight(height)
        r.setPrefHeight(height)
        r.setMaxHeight(height)
      case i: ImageView =>
        i.setFitHeight(height)
        roundPicture()
        sharpen(i)
      case _ => ()
    }
  }

  /** `"#rrggbb"`, or `""` for transparent. */
  private var background: String = ""
  private var radius: Double = 0.0
  private var borderWidth: Double = 0.0
  private var borderColor: String = ""
  def setBackgroundColor(hex: String): Unit = if (Hop.needed(this)) Hop(() => setBackgroundColor(hex)) else {
    background = hex
    paintBackground()
  }
  def setRadius(r: Double): Unit = if (Hop.needed(this)) Hop(() => setRadius(r)) else {
    radius = r
    paintBackground()
    roundClip()
    roundPicture()
  }
  /** An edge `width` pixels wide, inside the box. */
  def setBorder(width: Double, hex: String): Unit = if (Hop.needed(this)) Hop(() => setBorder(width, hex)) else {
    borderWidth = width
    borderColor = hex
    paintBackground()
  }
  private var gradient: Option[Paint] = None
  /** A linear gradient over the box (`everyui.Gradient`'s encoding), or none for `""`. */
  /** A radial gradient, its centre `x`, `y` and its radius in pixels, its stops from the centre out. */
  def setRadialGradient(x: Double, y: Double, radius: Double, width: Double, height: Double, stops: String): Unit = if (Hop.needed(this)) Hop(() => setRadialGradient(x, y, radius, width, height, stops)) else {
    gradient = if (stops.isEmpty) None else Some(new javafx.scene.paint.RadialGradient(0.0, 0.0, x, y,
      math.max(0.01, radius), false, CycleMethod.NO_CYCLE,
      everyui.Gradient.decode(stops).map { case (hex, at) => new Stop(at, Color.web(hex)) }*))
    paintBackground()
  }
  /** No mask: drawn whole. */
  def setMask(angle: Double, x: Double, y: Double, radius: Double, stops: String): Unit = ()
  /** The first layer is drawn (`setShadow`), without its spread: JavaFX's shadow takes none. */
  def setShadowLayers(layers: String): Unit = ()
  /** What is behind shows sharp: JavaFX blurs only a node's own drawing. */
  def setBackdropBlur(radius: Double): Unit = ()

  def setGradient(angle: Double, stops: String): Unit = if (Hop.needed(this)) Hop(() => setGradient(angle, stops)) else {
    gradient = RenderNode.linearGradient(angle, stops)
    paintBackground()
  }
  /** The letters painted with a gradient. */
  def setTextGradient(angle: Double, stops: String): Unit = if (Hop.needed(this)) Hop(() => setTextGradient(angle, stops)) else fx match {
    case t: Text => RenderNode.linearGradient(angle, stops).foreach(t.setFill)
    case _ => ()
  }
  /** JavaFX's cached bitmap of the node. */
  def setCached(cached: Boolean): Unit = if (Hop.needed(this)) Hop(() => setCached(cached)) else {
    ownCached = cached
    if (!turnedAsPicture) fx.setCache(cached)
  }
  private var ownCached = false
  // whether its motion turns or scales it as a picture now (`timelines`)
  private var turnedAsPicture = false

  private var motionTracks: List[everyui.motion.Track] = Nil
  /** The motion's timelines, run only while the node is in a shown window and visible (Motion): made on first use. */
  private var motion: Motion = null
  // its own scale and opacity, which a motion's are drawn over (`setScale`, `setOpacity`)
  private var ownScale: Double = 1.0
  private var ownOpacity: Double = 1.0
  // the properties the running timelines move (`Track.property`), which go back to the node's own as they stop
  private var moving: List[String] = Nil

  /** What the motion is for, told when it is set (a Roku logs it for everyui_debug_motion); nothing here. */
  def setMotionOwner(owner: () => String): Unit = ()
  def setMotion(tracks: List[everyui.motion.Track]): Unit = if (Hop.needed(this)) Hop(() => setMotion(tracks)) else {
    motionTracks = tracks
    if (tracks.nonEmpty || motion != null) {
      if (motion == null) motion = new Motion(fx, () => timelines(), () => still())
      motion.set(tracks.nonEmpty)
    }
  }

  /** What the stopped timelines moved, back as the node has it: a timeline stopped leaves its properties where it
    * stood (a busy Sync glyph turned into a done tick was drawn at the turn's last angle). */
  private def still(): Unit = {
    import everyui.motion.Track
    moving.foreach {
      case Track.Position =>
        fx.setTranslateX(0.0)
        fx.setTranslateY(0.0)
      case Track.Rotation => fx.setRotate(math.toDegrees(rotation))
      case Track.Opacity => fx.setOpacity(ownOpacity)
      case _ =>
        fx.setScaleX(ownScale)
        fx.setScaleY(ownScale)
    }
    moving = Nil
    if (turnedAsPicture) {
      turnedAsPicture = false
      fx.setCacheHint(javafx.scene.CacheHint.DEFAULT)
      fx.setCache(ownCached)
    }
  }

  /** Each track a timeline of the node's own properties, repeating: a position is its translation, on top of the
    * layout position it is placed by. */
  private def timelines(): List[javafx.animation.Timeline] = {
    import javafx.animation.{Animation, Interpolator, KeyFrame, KeyValue, Timeline}
    import javafx.util.Duration
    import everyui.motion.Track
    moving = motionTracks.map(_.property)
    // turned or scaled, it is drawn once and the picture turned each pulse, as the Qt layer turns its kept picture: words
    // drawn turned are laid out again at each angle (a font strike each), and a busy glyph cost a pulse's rendering
    if (moving.exists(p => p == Track.Rotation || p == Track.Scale)) {
      turnedAsPicture = true
      fx.setCache(true)
      fx.setCacheHint(if (moving.contains(Track.Scale)) javafx.scene.CacheHint.SCALE_AND_ROTATE else javafx.scene.CacheHint.ROTATE)
    }
    // a small node turning, breathing or fading in place (a busy glyph, a ring 24 points or less) changes 30 times a
    // second, as the Qt layer and Android step it: each change is the scene's bounds worked out again and a pulse drawn,
    // and a 13 px glyph a step under 1.5 px along its edge at 30 reads as smooth as at 60
    // (its size as given, or as laid out where none was: a motion starts before the first layout)
    val bounds = fx.getLayoutBounds
    val (w, h) = (if (explicitWidth > 0.0) explicitWidth else bounds.getWidth, if (explicitHeight > 0.0) explicitHeight else bounds.getHeight)
    val small = w > 0.0 && h > 0.0 && w <= 24.0 && h <= 24.0 &&
      !motionTracks.exists(_.property == Track.Position)
    val between = if (small) Interpolator.DISCRETE else Interpolator.LINEAR
    motionTracks.map { track =>
      val frames = (if (small) RenderNode.stepped(track.keys, track.seconds) else track.keys).map { k =>
        val at = Duration.seconds(k.at * track.seconds)
        def value(p: javafx.beans.value.WritableValue[Number], v: Double) = new KeyValue(p, Double.box(v), between)
        val values = track.property match {
          case Track.Position => List(value(fx.translateXProperty(), k.a), value(fx.translateYProperty(), k.b))
          case Track.Rotation => List(value(fx.rotateProperty(), math.toDegrees(k.a)))
          case Track.Opacity => List(value(fx.opacityProperty(), k.a))
          case _ => List(value(fx.scaleXProperty(), k.a), value(fx.scaleYProperty(), k.b))
        }
        new KeyFrame(at, values*)
      }
      val timeline = new Timeline(frames*)
      timeline.setCycleCount(Animation.INDEFINITE)
      timeline.setDelay(Duration.seconds(track.delay))
      timeline
    }
  }

  /** A soft shadow under the box, or none for `""`. */
  def setShadow(x: Double, y: Double, blur: Double, hex: String): Unit = if (Hop.needed(this)) Hop(() => setShadow(x, y, blur, hex)) else {
    dropShadow = if (hex.isEmpty) None else Some(new javafx.scene.effect.DropShadow(blur, x, y, Color.web(hex)))
    paintEffect()
    clipToBox()
  }
  /** A gaussian blur, its kernel three times the spread wide (as far as JavaFX goes), over the shadow if there is one. */
  /** Drawn `share` darker (0 as it is): its stand-in for a blur not drawn (`everyui.perf.Quality`), a ColorAdjust's
    * brightness, one pass of the colours rather than a blur's. */
  def setDarken(share: Double): Unit = if (Hop.needed(this)) Hop(() => setDarken(share)) else {
    darkened = share
    paintEffect()
  }
  private var darkened: Double = 0.0
  def setBlur(radius: Double): Unit = if (Hop.needed(this)) Hop(() => setBlur(radius)) else {
    blurRadius = radius
    paintEffect()
  }
  private var dropShadow: Option[javafx.scene.effect.DropShadow] = None
  private var blurRadius: Double = 0.0
  private def paintEffect(): Unit = {
    val blurred = if (blurRadius <= 0.0) dropShadow.orNull
      else {
        val gaussian = new javafx.scene.effect.GaussianBlur(math.min(63.0, blurRadius * 3.0))
        dropShadow.foreach(s => gaussian.setInput(s))
        gaussian
      }
    if (darkened <= 0.0) fx.setEffect(blurred)
    else {
      val dark = new javafx.scene.effect.ColorAdjust(0.0, 0.0, -math.min(1.0, darkened), 0.0)
      if (blurred != null) dark.setInput(blurred)
      fx.setEffect(dark)
    }
  }
  /** Lines of wrapped text keep the face's own spacing here. */
  def setLineHeight(px: Double): Unit = ()
  /** Extra space after each letter, in pixels: JavaFX spaces no letters, so the words take the spaced width and their
    * letters sit as the face sets them (`LetterSpacing`). */
  /** A variable face's optical sizing and axes: a browser's to set (`FontFeature.opticalSizing`); drawn here as the
    * platform draws the face. */
  def setFontAxes(opticalSizing: String, variations: String): Unit = ()
  def setLetterSpacing(px: Double): Unit = letterSpacing = px
  private var letterSpacing: Double = 0.0
  private var runs: List[everyui.text.TextRun] = Nil
  /** Slanted: the family's registered italic, or the system's, where it has one (`RichFlow.font`), else its upright
    * letters sheared (`Oblique`); the measured width is the words' as drawn. A field in a family with no italic stays
    * upright. */
  def setItalic(on: Boolean): Unit = if (Hop.needed(this)) Hop(() => setItalic(on)) else if (on != italic) {
    italic = on
    fx match {
      case f: RichFlow => f.setItalic(on)
      case _ => setFont(fontFamily, fontWeight, fontSize)
    }
  }
  private var italic: Boolean = false
  private var fontFamily: String = ""
  private var fontWeight: Int = 400
  /** A link is followed by its click; there is no address to show. */
  def setHref(href: String, newTab: Boolean): Unit = ()
  /** A drop-down draws itself here (`everyui.component.Select`): the node is its words. */
  def setOptions(labels: List[String]): Unit = ()
  /** A drop-down's look, its open list in the theme's colours: a browser's only, a drop-down drawing itself here. */
  def setDropDown(background: String, text: String, highlight: String, chosen: String, edge: String,
                  inset: Double): Unit = ()
  /** Styled runs: each in its own style in a `RichFlow` (`Nodes.richText`, a `RichText`'s node). A plain `Text` is one
    * style, so there they are drawn as the paragraph's own, their words run together, underlined where every word of
    * them is (a subtitle underlined whole), since a line under part of it cannot be. */
  def setRuns(runs: List[everyui.text.TextRun], follow: String => Unit): Unit = if (Hop.needed(this)) Hop(() => setRuns(runs, follow)) else {
    this.runs = runs
    fx match {
      case f: RichFlow =>
        f.setRuns(runs, follow)
        if (textDirection == "auto") applyAlign()
        TextSelection.touched(f)
      case _ => setPlainRuns(runs)
    }
  }

  /** Whether the pictures among its runs' words move: JavaFX plays a GIF among them by itself (`RichFlow.picture`), each
    * in a node of its own, and has no way to stop one. */
  def setRunsPlaying(on: Boolean): Unit = ()

  /** The run drawn under `x`, `y` in its own box, in the app's units, where its runs are styled (`RichFlow.runAt`):
    * none for a plain `Text`. */
  def runAt(x: Double, y: Double): Option[everyui.text.TextRun] = fx match {
    case f: RichFlow => f.runAt(x, y)
    case _ => None
  }

  /** Where the words from character `from` up to `to` of its runs' words are drawn, in its own box
    * (`RichFlow.wordBoxes`): none for a plain `Text`. */
  def wordBoxes(from: Int, to: Int): Vector[everyui.spatial.Rect] = fx match {
    case f: RichFlow => f.wordBoxes(from, to)
    case _ => Vector.empty
  }

  private def setPlainRuns(runs: List[everyui.text.TextRun]): Unit = {
    setText(runs.map(_.text).mkString)
    fx match {
      case t: Text => t.setUnderline(runs.exists(_.text.nonEmpty) && runs.forall(r => r.underline || r.text.isEmpty))
      case _ => ()
    }
  }

  private def paintBackground(): Unit = fx match {
    case p: Pane =>
      val corners = if (radius > 0.0) new CornerRadii(radius) else null
      val fills = List(
        Option.when(background.nonEmpty)(new BackgroundFill(Color.web(background), corners, null)),
        gradient.map(g => new BackgroundFill(g, corners, null))).flatten
      p.setBackground(if (fills.isEmpty) null else new Background(fills*))
      p.setBorder(if (borderColor.isEmpty || borderWidth <= 0.0) null
        else new Border(new BorderStroke(Color.web(borderColor), RenderNode.edgeStyle(radius, borderWidth), corners,
          new BorderWidths(borderWidth))))
    case _ => ()
  }

  /** Every node is placed by its layout position, so there is no position type to set. */
  /** Whether the mouse is over it as what is under a still mouse moves: JavaFX looks again at every pulse, so its
    * enter and exit say it already. */
  def onOver(told: Boolean => Unit): Unit = ()
  /** Whether what hears `kind` here only watches it (a tip's hold): Android's alone, where the view a touch starts on
    * has all of it; here a press reaches what holds this as well. */
  def watchesOnly(kind: PointerKind, only: Boolean): Unit = ()
  /** A pointer event of `kind` ("down", "up", "move", "enter", "leave", "click", or "wheel" with its deltas) with its
    * place in the app's units: the scene's over the size the app is drawn at (`Host.unscaled`). */
  def onPointer(kind: PointerKind, f: (Double, Double) => Unit): Unit = if (Hop.needed(this)) Hop(() => onPointer(kind, f)) else if (kind == PointerKind.Wheel)
    fx.addEventHandler(ScrollEvent.SCROLL, (e: ScrollEvent) => {
      Platform.pointed(0, e.isControlDown, e.isMetaDown, e.isAltDown, e.isShiftDown)
      // which turn it is: two notches of a wheel within `Pointer.hold` are two
      Platform.pointedEvent(e.getPickResult)
      // a touchpad's where JavaFX says fingers turned it, or it glides on after them; a wheel's notches otherwise (GTK's
      // smooth scroll gives a touchpad's turn no mark of its own, so on Linux it is taken for a wheel's)
      everyui.event.Pointer.wheelFine = e.getTouchCount > 0 || e.isInertia
      f(-e.getDeltaX, -e.getDeltaY)
    })
  else if (kind == PointerKind.Menu) {
    fx.setPickOnBounds(true)
    fx.addEventHandler(javafx.scene.input.ContextMenuEvent.CONTEXT_MENU_REQUESTED,
      (e: javafx.scene.input.ContextMenuEvent) => {
        // a finger's, where the press it came of was (a touch held), never the menu key's
        Platform.pointed(2, Platform.modifiers().ctrl, Platform.modifiers().meta, Platform.modifiers().alt,
          Platform.modifiers().shift, !e.isKeyboardTrigger && Platform.pointerFinger())
        f(Host.unscaled(e.getSceneX), Host.unscaled(e.getSceneY))
      })
  }
  else {
    val kinds = Map(PointerKind.Down -> MouseEvent.MOUSE_PRESSED, PointerKind.Up -> MouseEvent.MOUSE_RELEASED, PointerKind.Move -> MouseEvent.MOUSE_MOVED,
      PointerKind.Enter -> MouseEvent.MOUSE_ENTERED, PointerKind.Leave -> MouseEvent.MOUSE_EXITED, PointerKind.Click -> MouseEvent.MOUSE_CLICKED)
    fx.setPickOnBounds(true)   // a transparent Pane is not hit-tested unless told to be
    // a click made of a press on one thing and a release on another is not one (PressOwner)
    if (kind == PointerKind.Click) PressOwner.mark(fx)
    // and it is what a press on words inside it meets, which keep their selection (`TextSelection`)
    if (kind == PointerKind.Click) fx.getProperties.put(TextSelection.clickKey, java.lang.Boolean.TRUE)
    // a click is the primary button's, as a browser's is: the others have their own uses (a menu, a tab closed)
    // and an enter or an exit heard with whether the pointer moved, or only what is under it (`FxPointerMoves`)
    val crossing = kind == PointerKind.Enter || kind == PointerKind.Leave
    if (crossing) FxPointerMoves.watch(Host.scene)
    fx.addEventHandler(kinds(kind), (e: MouseEvent) => if (kind != PointerKind.Click ||
      (e.getButton == MouseButton.PRIMARY && !PressOwner.splits(e))) {
      pointed(e)
      if (crossing) FxPointerMoves.judge(e)(f(Host.unscaled(e.getSceneX), Host.unscaled(e.getSceneY)))
      else f(Host.unscaled(e.getSceneX), Host.unscaled(e.getSceneY))
    })
    // a pointer moving with a button held is a drag, which JavaFX sends only to the node it went down on: a move all
    // the same, as a browser's pointermove is, so a split's handle follows it
    if (kind == PointerKind.Move) fx.addEventHandler(MouseEvent.MOUSE_DRAGGED, (e: MouseEvent) => {
      pointed(e)
      f(Host.unscaled(e.getSceneX), Host.unscaled(e.getSceneY))
    })
  }

  private def pointed(e: MouseEvent): Unit = {
    val button = if (e.getButton == MouseButton.MIDDLE) 1 else if (e.getButton == MouseButton.SECONDARY) 2 else 0
    // a touch screen's finger comes as the mouse, made from the touch
    Platform.pointed(button, e.isControlDown, e.isMetaDown, e.isAltDown, e.isShiftDown, e.isSynthesized)
    Platform.pointedEvent(e.getPickResult)
  }

  /** The shared ScrollContainer shifts the content; the node only clips. */
  def setScrollable(vertical: Boolean, horizontal: Boolean): Unit = ()
  def setScrollLeft(x: Double): Unit = ()
  /** The shared ScrollContainer moves the content itself, so the node never scrolls on its own. */
  def onScrolled(f: () => Unit): Unit = ()
  /** A scroll that runs from its left in every language: the shared ScrollContainer counts it so here. */
  def setLeftToRight(): Unit = ()
  /** The shared ScrollContainer draws no scrollbar here. */
  def setScrollbarColor(hex: String): Unit = ()
  def setScrollbarShown(shown: Boolean): Unit = ()
  /** The shared ScrollContainer turns a wheel turned down over a rail along it (`wheelAlong`): nothing for the node. */
  def setWheelAlong(on: Boolean): Unit = ()
  /** Hidden from the page by the scroll it is in, out of its view, and found again by the page's find (the web's): here
    * a scroll hides what is out of its view by `setVisible` (`Component.scrollOut`), and nothing is done. */
  def setCulled(culled: Boolean, found: () => Unit): Unit = ()
  /** Its ends faded to clear over `start` and `end` pixels (its left and right, or its top and bottom), showing what is
    * behind: its clip (`setClip`) filled with a gradient from clear to solid and back, which JavaFX draws through as
    * a mask, set again as the clip is. */
  def setEdgeFade(horizontal: Boolean, start: Double, end: Double): Unit = if (Hop.needed(this)) Hop(() => setEdgeFade(horizontal, start, end)) else {
    fade = (horizontal, start, end)
    faded()
  }
  private var fade: (Boolean, Double, Double) = (false, 0.0, 0.0)
  // the clip's fill for the fade: solid where there is none, so the clip is a plain one, as JavaFX cuts fastest
  private def faded(): Unit = clipShape.foreach { r =>
    val (across, start, end) = fade
    val length = if (across) r.getWidth else r.getHeight
    if ((start <= 0.0 && end <= 0.0) || length <= 0.0) {
      r.setFill(Color.BLACK)
      fx.getClip match {
        case g: javafx.scene.Group if g.getChildren.contains(r) =>
          fx.setClip(null)
          g.getChildren.remove(r)
          fx.setClip(r)
        case _ => ()
      }
    }
    else {
      val a = math.min(0.5, start / length)
      val b = math.max(0.5, 1.0 - end / length)
      r.setFill(new LinearGradient(0.0, 0.0, if (across) length else 0.0, if (across) 0.0 else length, false,
        CycleMethod.NO_CYCLE, new Stop(0.0, if (start > 0.0) Color.TRANSPARENT else Color.BLACK),
        new Stop(a, Color.BLACK), new Stop(b, Color.BLACK),
        new Stop(1.0, if (end > 0.0) Color.TRANSPARENT else Color.BLACK)))
      // in a group: a rectangle alone is cut to as a plain one, its fill not looked at
      fx.getClip match {
        case g: javafx.scene.Group if g.getChildren.contains(r) => ()
        case _ =>
          // (a node is the clip of one node at a time, so it is let go as one before the group takes it)
          fx.setClip(null)
          fx.setClip(new javafx.scene.Group(r))
      }
    }
  }
  // the rectangle `setClip` cut it to last
  private var clipShape: Option[Rectangle] = None
  def setScrollTop(y: Double): Unit = ()
  /** How far the node has scrolled its own overflow: a box of lines its words (`InputView.scrolled`); nothing else, here,
    * where the ScrollContainer shifts the content. */
  def scrolled(horizontal: Boolean): Double = fx match {
    case a: javafx.scene.control.TextArea => if (horizontal) a.getScrollLeft else a.getScrollTop
    case _ => 0.0
  }
  def scrollSmoothly(to: Double, horizontal: Boolean): Unit = ()
  /** Whether the platform draws this: what a scroll has out of sight is not drawn at all. */
  def setVisible(visible: Boolean): Unit = if (Hop.needed(this)) Hop(() => setVisible(visible)) else if (fx.isVisible != visible) {
    fx.setVisible(visible)
    // what moves in it, or is it, runs only while it can be seen (Motion)
    Motion.visibilityChanged()
  }
  /** Laid out while hidden: a hidden node is laid out here already, and measures where it is. */
  def setLaidOutHidden(on: Boolean): Unit = ()
  def setOpacity(opacity: Double): Unit = if (Hop.needed(this)) Hop(() => setOpacity(opacity)) else {
    ownOpacity = opacity
    fx.setOpacity(opacity)
  }

  /** What shows of it cut to `width` by `height`, with its corners rounded as its own are (`setRadius`), as the web's
    * overflow is: a header band or a picture in a rounded box does not show square corners inside it. */
  def setClip(width: Double, height: Double): Unit = if (Hop.needed(this)) Hop(() => setClip(width, height)) else {
    val r = new Rectangle(width, height)
    clipShape = Some(r)
    fx.setClip(r)
    roundClip()
    faded()
  }
  // cut to its box by its container (`Container.clipsToBox`) while it casts no shadow, as JavaFX cuts a node's own
  // effect with its clip. To a rectangle, its corners left square: Prism cuts to one as it draws, where a rounded
  // clip is drawn through a mask, slower, and its edge drawn again over the box's own. A clip of its own (`setClip`)
  // is left as it is.
  private var boxClip: Rectangle = null
  private var boxWanted = false
  def setBoxClip(on: Boolean, width: Double, height: Double): Unit = if (Hop.needed(this)) Hop(() => setBoxClip(on, width, height)) else {
    boxWanted = on
    if (boxClip == null) boxClip = new Rectangle(width, height)
    else {
      boxClip.setWidth(width)
      boxClip.setHeight(height)
    }
    clipToBox()
  }
  private def clipToBox(): Unit =
    if (boxWanted && dropShadow.isEmpty) {
      if (fx.getClip == null) fx.setClip(boxClip)
    }
    else if (boxClip != null && (fx.getClip eq boxClip)) fx.setClip(null)
  private def roundClip(): Unit = fx.getClip match {
    case r: Rectangle if !(r eq boxClip) =>
      r.setArcWidth(radius * 2.0)
      r.setArcHeight(radius * 2.0)
    case _ => ()
  }
  // a picture cut to its rounded box, as the web's border-radius cuts an <img>: a picture has no ground to round, and
  // was drawn square (`MenuPictureView`). Only a rounded one is clipped, a mask JavaFX draws through
  private var cornerClip: Rectangle = null
  private def roundPicture(): Unit = fx match {
    case i: ImageView if radius > 0.0 =>
      if (cornerClip == null) {
        cornerClip = new Rectangle()
        i.setClip(cornerClip)
      }
      cornerClip.setWidth(i.getFitWidth)
      cornerClip.setHeight(i.getFitHeight)
      cornerClip.setArcWidth(radius * 2.0)
      cornerClip.setArcHeight(radius * 2.0)
    case i: ImageView if cornerClip != null =>
      i.setClip(null)
      cornerClip = null
    case _ => ()
  }
  /** Its plain tip, made as the pointer first comes over it (`LazyTip`). */
  def setTooltip(text: String): Unit = if (Hop.needed(this)) Hop(() => setTooltip(text)) else LazyTip.set(fx, text)
  /** What a screen reader hears of it after its name, as JavaFX's help text, with "busy" while it is being updated
    * (`setUpdating`) and "unavailable" while out of use (`setDisabled`). */
  /** No guess at the words' width here: they are measured. */
  def textWidthGuess(): Double = -1.0
  def setDescription(text: String): Unit = if (Hop.needed(this)) Hop(() => setDescription(text)) else {
    help = text
    sayHelp()
  }
  private var help = ""
  private var busyNow = false
  private var outOfUse = false
  private def sayHelp(): Unit = {
    val words = List(if (outOfUse) everyui.i18n.Words.unavailable else "", help,
      if (busyNow) everyui.i18n.Words.busy else "").filter(_.nonEmpty).mkString(". ")
    fx.setAccessibleHelp(if (words.isEmpty) null else words)
  }
  /** JavaFX has no word for a wrong value: why it is wrong is said in its help text (`setDescription`). */
  def setInvalid(on: Boolean): Unit = ()
  /** Being updated, said in its help text. */
  def setUpdating(on: Boolean): Unit = if (Hop.needed(this)) Hop(() => setUpdating(on)) else {
    busyNow = on
    sayHelp()
  }
  /** A drawing's figures (everyui.draw.Drawing): an SVGPath each, stroked and filled as it says. */
  def setFigures(figures: List[everyui.draw.Figure]): Unit = if (Hop.needed(this)) Hop(() => setFigures(figures)) else fx match {
    case p: Pane =>
      p.getChildren.setAll(figures.map { f =>
        val shape = new javafx.scene.shape.SVGPath()
        shape.setContent(f.path.svg)
        shape.setFill(f.fill.map(RenderNode.paintOf).orNull)
        shape.setStroke(f.stroke.map(RenderNode.paintOf).orNull)
        shape.setStrokeWidth(f.width)
        if (f.evenOdd) shape.setFillRule(javafx.scene.shape.FillRule.EVEN_ODD)
        shape.setStrokeLineCap(javafx.scene.shape.StrokeLineCap.ROUND)
        shape.setStrokeLineJoin(javafx.scene.shape.StrokeLineJoin.ROUND)
        shape.setMouseTransparent(true)
        shape: Node
      }*)
    case _ => ()
  }
  /** Only a web page scrolls under a finger that drags: nothing to do here. */
  def setTouchDrags(on: Boolean): Unit = ()
  /** Drawn past the edges of the screen, to the window's: there is nothing past them here (`Platform.windowBox`). */
  def setPastScreen(on: Boolean): Unit = ()
  def setTouchScrolls(on: Boolean): Unit = ()
  /** Only a page is read for how far a list has scrolled: nothing to do here. */
  def setScrolled(at: Double, furthest: Double): Unit = ()
  /** Its words, and those under it, selected by a drag (a double click's word, a third click's words, Shift and a click
    * carrying it on) and copied by Ctrl+C, under the I-beam; what answers a click in it keeps its words its own
    * (`TextSelection`, which tells a press on them to `Pointer.pressedText`, so that a list's row is not dragged from
    * there). */
  def setSelectable(on: Boolean): Unit = if (Hop.needed(this)) Hop(() => setSelectable(on)) else TextSelection.setSelectable(fx, on)
  /** Every word in it selected, as the browser's Select All selects a page's. */
  def selectText(): Unit = if (Hop.needed(this)) Hop(() => selectText()) else TextSelection.selectAll(fx)
  /** Whether words are selected and the selection reaches into it. */
  def holdsSelection(): Boolean = TextSelection.holds(fx)
  /** What it is when selected words are copied (`Component.copyAs`), which `TextSelection` reads as a copy is made. */
  def setCopyAs(tag: String): Unit = if (Hop.needed(this)) Hop(() => setCopyAs(tag)) else TextSelection.setCopyAs(fx, tag)
  /** The pointer's shape over it, by its CSS name ("col-resize", "row-resize", "pointer", "text"); "" for the default. */
  def setCursor(name: String): Unit = if (Hop.needed(this)) Hop(() => setCursor(name)) else {
    // the app's own shape, which the I-beam over words that can be selected does not take back
    if (fx.hasProperties) fx.getProperties.remove(TextSelection.beamKey)
    fx.setCursor(name match {
      case "col-resize" | "ew-resize" => javafx.scene.Cursor.H_RESIZE
      case "row-resize" | "ns-resize" => javafx.scene.Cursor.V_RESIZE
      case "pointer" => javafx.scene.Cursor.HAND
      case "text" => javafx.scene.Cursor.TEXT
      case "move" => javafx.scene.Cursor.MOVE
      case _ => null
    })
  }

  def setPositionType(name: String): Unit = ()

  /** `"normal"` (or `"pre-wrap"`, `"pre-line"`, which keep the words' own line breaks as a text node always does here)
    * wraps a text node at its width; anything else keeps it on one line. */
  def setWhiteSpace(value: String): Unit = if (Hop.needed(this)) Hop(() => setWhiteSpace(value)) else fx match {
    case _: RichFlow => wrapping = value != "nowrap" && value != "pre"
    case t: Text =>
      wrapping = value == "normal" || value == "pre-wrap" || value == "pre-line"
      applyAlign()
    // a box of lines: "pre" and "nowrap" keep each line whole, scrolled sideways
    case a: TextArea => a.setWrapText(value != "nowrap" && value != "pre")
    case _ => ()
  }
  /** How many columns apart a tab's stops are in its words: a text node's, a paragraph's, and a box of lines' (the
    * text node of its skin, set once that is made). */
  def setTabSize(columns: Int): Unit = if (Hop.needed(this)) Hop(() => setTabSize(columns)) else fx match {
    case t: Text => t.setTabSize(columns)
    case f: RichFlow => f.setTabSize(columns)
    case a: TextArea =>
      // by a class its sheet sets the size by (`areaSheet`), reaching the text node of its skin whenever that is made
      a.getStyleClass.removeIf(_.startsWith("tabs-"))
      a.getStyleClass.add("tabs-" + math.max(1, math.min(16, columns)))
    case _ => ()
  }

  /** "start", "center" or "end", resolved against the window's direction (`Platform.setDirection`). */
  /** A shadow behind the letters: not drawn here. */
  def setTextShadow(x: Double, y: Double, blur: Double, hex: String): Unit = ()
  /** An edge round the letters, `width` each side, or none for "": the text's own stroke, laid outside the letters so
    * it never eats into them, as Android's is. */
  def setTextOutline(width: Double, hex: String): Unit = if (Hop.needed(this)) Hop(() => setTextOutline(width, hex)) else fx match {
    case t: Text =>
      if (hex.isEmpty) t.setStroke(null)
      else {
        t.setStroke(Color.web(hex))
        t.setStrokeWidth(width)
        t.setStrokeType(StrokeType.OUTSIDE)
        t.setStrokeLineJoin(StrokeLineJoin.ROUND)
      }
    case _ => ()
  }
  /** What the node is to a screen reader (JavaFX's, on Windows and macOS): its role, by the nearest of JavaFX's own,
    * and its name. A control of JavaFX's (a text field) keeps its own role. */
  // whether its name was worked out at a focus (`accessibleFocus`), rather than given (`setSemantics`)
  private var named = false
  // whether a list's name is the row under its cursor (`setActiveRow`), which the focus arriving leaves as it is
  private var rowSaid = false
  def setSemantics(role: String, level: Int, label: String): Unit = if (Hop.needed(this)) Hop(() => setSemantics(role, level, label)) else {
    if (!fx.isInstanceOf[javafx.scene.control.Control]) fx.setAccessibleRole(
      if (role.nonEmpty) RenderNode.accessibleRole(role)
      else if (fx.isInstanceOf[javafx.scene.Parent]) javafx.scene.AccessibleRole.PARENT
      else javafx.scene.AccessibleRole.NODE)
    fx.setAccessibleRoleDescription(if (role == "heading") "heading" else null)
    named = false
    rowSaid = false
    fx.setAccessibleText(if (label.isEmpty) null else label)
  }
  def setSemanticState(range: Option[everyui.component.types.SemanticRange], checked: Option[Boolean],
                       expanded: Option[Boolean], selected: Option[Boolean], sort: String,
                       current: Boolean, description: String): Unit =
    if (Hop.needed(this)) Hop(() => setSemanticState(range, checked, expanded, selected, sort, current, description))
    else {
      fx.setAccessibleHelp(if (description.isEmpty) null else description)
      // one of a set chosen or not (a tab in front), answered as SELECTED (`Related`), a reader told when it changes
      fx match {
        case r: Related if r.chosen != selected =>
          r.chosen = selected
          fx.notifyAccessibleAttributeChanged(javafx.scene.AccessibleAttribute.SELECTED)
        case _ => ()
      }
      // and what it opens open or not (a menu's entry with a submenu), answered as EXPANDED
      fx match {
        case r: Related if r.expanded != expanded =>
          r.expanded = expanded
          fx.notifyAccessibleAttributeChanged(javafx.scene.AccessibleAttribute.EXPANDED)
        case _ => ()
      }
    }
  /** What a reader that reads no tree of its own is told as the focus lands here (`everyui.access.Spoken`): nothing
    * here, where the reader reads the platform's own tree (`accessibleFocus`). */
  def readerFocus(describer: () => String, spoken: () => String): Unit = ()
  /** The focus landed here: the window's focus put on this node too, so a screen reader follows it and reads it by
    * its role and name (setSemantics), while the keys are still heard by the app (`onKey`, a filter on the scene). A
    * node given no name is named by `name` (`Access.nameOf`: the words inside it, its tooltip), which JavaFX does not
    * work out for itself. A text field or an embed (a web view) takes the window's focus itself, and keeps it. */
  def accessibleFocus(click: () => Unit, name: () => String): Unit = if (Hop.needed(this)) Hop(() => accessibleFocus(click, name)) else {
    if (!fx.isInstanceOf[javafx.scene.control.Control] && !rowSaid && (fx.getAccessibleText == null || named)) {
      named = true
      val said = name()
      fx.setAccessibleText(if (said.isEmpty) null else said)
    }
    val takes = fx.isInstanceOf[TextInputControl] || Host.embedOf(fx).nonEmpty || fx.lookup(".text-input") != null
    // the focus already in it: a text field or a web view inside it
    val owner = Option(Host.scene).flatMap(s => Option(s.getFocusOwner))
    val holds = owner.exists(o => Iterator.iterate(o)(_.getParent).takeWhile(_ != null).contains(fx))
    if (!takes && !holds && fx.getScene != null && !fx.isFocused) fx.requestFocus()
  }
  /** A ring in `hex` round the node, where the focus layer draws one for it (`Focus.ring`), as a hard shadow its own
    * shape, `width` wide (3 where negative; a shadow sits on the edge, so `offset` is not drawn); "" takes it away. A
    * node with an effect of its own (a blur, a tint) keeps it, and draws no ring. */
  def setFocusRing(hex: String, radius: Double, width: Double, offset: Double): Unit =
    if (Hop.needed(this)) Hop(() => setFocusRing(hex, radius, width, offset))
    else if (hex.isEmpty) {
      if (fx.getEffect eq focusRing) fx.setEffect(null)
      focusRing = null
    }
    else if (fx.getEffect == null || (fx.getEffect eq focusRing)) {
      focusRing = new javafx.scene.effect.DropShadow(javafx.scene.effect.BlurType.ONE_PASS_BOX, Color.web(hex),
        if (width < 0.0) 3.0 else width, 1.0, 0.0, 0.0)
      fx.setEffect(focusRing)
    }
  private var focusRing: javafx.scene.effect.Effect = null

  /** The row under a list's cursor (`VirtualList`), named to a screen reader as the list's own name while it has the
    * focus: JavaFX's readers hear a node's name change, and a list EveryUI makes is not one of JavaFX's ListViews. */
  def setActiveRow(row: RenderNode, name: () => String): Unit = if (Hop.needed(this)) Hop(() => setActiveRow(row, name)) else {
    rowSaid = true
    fx.setAccessibleText(name())
    fx.notifyAccessibleAttributeChanged(javafx.scene.AccessibleAttribute.TEXT)
  }
  /** A field's list of completions (`FieldCompletion`): JavaFX has no active descendant, so while a row of it is lit
    * the field is named by that row, as a list is by the row under its cursor, and given its own name back as the list
    * closes. A press on the list takes no focus here anyway (`holdFocusOnPress`). */
  def setCompletionList(on: Boolean, list: Option[RenderNode], active: Option[RenderNode], name: () => String): Unit =
    if (Hop.needed(this)) Hop(() => setCompletionList(on, list, active, name))
    else if (active.nonEmpty) {
      if (!completionSaid) ownName = fx.getAccessibleText
      completionSaid = true
      fx.setAccessibleText(name())
      fx.notifyAccessibleAttributeChanged(javafx.scene.AccessibleAttribute.TEXT)
    }
    else if (completionSaid) {
      completionSaid = false
      fx.setAccessibleText(ownName)
      fx.notifyAccessibleAttributeChanged(javafx.scene.AccessibleAttribute.TEXT)
    }
  // whether a field is named by its lit completion (`setCompletionList`), and its own name meanwhile
  private var completionSaid = false
  private var ownName: String = null
  /** A press takes no focus from a field here: JavaFX moves it only to a control that asks. */
  def holdFocusOnPress(): Unit = ()
  def setAlt(text: String): Unit = ()

  def setTextAlign(value: String): Unit = if (Hop.needed(this)) Hop(() => setTextAlign(value)) else {
    align = value
    applyAlign()
  }

  /** Which way the words run: "" the window's, "auto" their own (JavaFX has no such setting, so the first letter
    * with a direction is found here, again as the words change), "ltr" or "rtl". */
  def setTextDirection(value: String): Unit = if (Hop.needed(this)) Hop(() => setTextDirection(value)) else {
    textDirection = value
    applyAlign()
  }

  /** A text node breaks a word too long for its line where it must already. */
  def setWrapAnywhere(on: Boolean): Unit = ()
  /** Words that wrap are measured whole on one line here already, and wrap only at a width or a limit. */
  def setTextWhole(on: Boolean): Unit = ()
  /** Words cut by the platform itself as it draws them (Qt's layer): none here, where `TextView` measures and cuts
    * them, so it takes no cut (false). */
  def setTextCut(width: Double, lines: Int, side: String): Boolean = false
  /** Whether the platform's own cut (`setTextCut`) cut the words short: never here. */
  def textElided(): Boolean = false
  /** Words cut short to fit (`TextView.maxWidth`, `maxLines`) are cut by measuring alone; words that wrap and are
    * given no width of their own wrap at `width` where they would run past it (kept to their box). */
  /** Whether words held to a limit (`setTextLimit`) wrap at it here: they do. */
  def wrapsToLimit(): Boolean = true
  def setTextLimit(width: Double, lines: Int): Unit = if (Hop.needed(this)) Hop(() => setTextLimit(width, lines)) else fx match {
    case t: Text if wrapping && explicitWidth < 0.0 =>
      wrapLimit = 0.0
      applyAlign()
      if (width > 0.0 && t.getLayoutBounds.getWidth > width) {
        wrapLimit = width
        applyAlign()
      }
    case _ => ()
  }
  /** Words measure as they will be drawn from the moment they are set. */
  def textMeasurable(ready: () => Unit): Boolean = true

  /** Text's alignment and wrap width, a field's alignment and orientation, for the alignment and the direction. A line
    * that is neither wrapped nor aligned away from the left keeps no wrap width, so it never wraps. */
  private[render] def applyAlign(): Unit = {
    val centred = align == "center"
    // the words' own direction, where they are given one: a text turned right to left takes its left as its start
    val rtl = if (textDirection != "auto") everyui.text.Bidi.rightToLeft(textDirection, "", Host.rtl)
      else (fx match {
        // (a paragraph's runs read one by one, not joined into its words at every change)
        case f: RichFlow => f.firstStrong
        case _ => everyui.text.Bidi.firstStrong(getText())
      }).getOrElse(Host.rtl)
    val right = (align == "end") != rtl
    val turned = textDirection.nonEmpty && rtl
    val orientation = if (textDirection.isEmpty) NodeOrientation.INHERIT
      else if (rtl) NodeOrientation.RIGHT_TO_LEFT else NodeOrientation.LEFT_TO_RIGHT
    val side = if (centred) TextAlignment.CENTER else if (right != turned) TextAlignment.RIGHT else TextAlignment.LEFT
    fx match {
      case t: Text =>
        t.setNodeOrientation(orientation)
        t.setTextAlignment(side)
        t.setWrappingWidth(if ((wrapping || centred || right) && explicitWidth > 0.0) explicitWidth
          else if (wrapping && wrapLimit > 0.0) wrapLimit else 0.0)
      case f: RichFlow =>
        f.setNodeOrientation(orientation)
        f.setSide(side)
      case f: TextInputControl =>
        // a field turns whole with the way its words run (the window's, or their own), so its alignment stays
        // logical: left is where it starts; where it sits is the layout's
        val turned = if (everyui.text.Bidi.rightToLeft(textDirection, f.getText, Host.rtl)) NodeOrientation.RIGHT_TO_LEFT
          else NodeOrientation.LEFT_TO_RIGHT
        f match {
          case t: TextField =>
            t.setAlignment(if (centred) Pos.CENTER else if (align == "end") Pos.CENTER_RIGHT else Pos.CENTER_LEFT)
            t.setNodeOrientation(turned)
          // a box of lines keeps the window's unless given its own (JavaFX's wrapping of right-to-left lines: RtlText)
          case _ => f.setNodeOrientation(if (textDirection.isEmpty) NodeOrientation.INHERIT else turned)
        }
      case _ => ()
    }
  }

  /** A text field's contents. */
  def getValue(): String = fx match {
    case f: TextInputControl => f.getText
    case _ => ""
  }
  def setValue(value: String): Unit = if (Hop.needed(this)) Hop(() => setValue(value)) else fx match {
    case f: TextInputControl =>
      f.setText(value)
      f.positionCaret(value.length)
    case _ => ()
  }
  def setPlaceholder(text: String): Unit = if (Hop.needed(this)) Hop(() => setPlaceholder(text)) else fx match {
    case f: TextInputControl => f.setPromptText(text)
    case _ => ()
  }
  // a desktop keyboard's Enter says nothing of what it does
  def setInputAction(action: String): Unit = ()
  // what a field asks for (`Autofill.token`): nothing here fills fields
  def setAutofill(token: String, section: String, name: String, passkey: Boolean, literal: Boolean,
    numeric: Boolean): Unit = ()
  // a form (`everyui.form.Form`) is a container here: nothing sends it but the app, and nothing offers to save it
  def onSubmit(f: () => Unit): Unit = ()
  def formDone(saved: Boolean): Unit = ()
  def setHiddenUsername(username: String): Unit = ()
  /** Every edit of a text field, with its new contents. */
  def onValue(f: String => Unit): Unit = if (Hop.needed(this)) Hop(() => onValue(f)) else fx match {
    case field: TextInputControl => field.textProperty.addListener(new ChangeListener[String] {
      override def changed(o: ObservableValue[? <: String], was: String, now: String): Unit = {
        // words running by their own first letter turn the field as they change
        if (textDirection == "auto") applyAlign()
        f(now)
      }
    })
    case _ => ()
  }
  /** A paste into a text field (Ctrl+V, Shift+Insert, the context menu's Paste), put to `f` with its words before they
    * land (`Pasting`). */
  def onPaste(f: String => everyui.component.types.PasteAction): Unit = if (Hop.needed(this)) Hop(() => onPaste(f)) else fx match {
    case field: TextInputControl => Pasting.hook(field, f)
    case _ => ()
  }
  /** The pictures and files of a paste into a text field, handed to `f` where `wanted` says (`Pasting`). */
  def onPasteFiles(wanted: () => Boolean, f: List[everyui.file.PickedFile] => Unit): Unit = if (Hop.needed(this)) Hop(() => onPasteFiles(wanted, f)) else fx match {
    case field: TextInputControl => Pasting.hookFiles(field, wanted, f)
    case _ => ()
  }
  /** A text field taking the keyboard focus itself (a click on it). */
  def onInputFocus(f: () => Unit): Unit = if (Hop.needed(this)) Hop(() => onInputFocus(f)) else fx match {
    case field: TextInputControl => field.focusedProperty.addListener(new ChangeListener[java.lang.Boolean] {
      override def changed(o: ObservableValue[? <: java.lang.Boolean], was: java.lang.Boolean, now: java.lang.Boolean): Unit = if (now) f()
    })
    case _ => ()
  }
  /** A text field losing the keyboard. */
  def onInputDone(f: () => Unit): Unit = if (Hop.needed(this)) Hop(() => onInputDone(f)) else fx match {
    case field: TextInputControl => field.focusedProperty.addListener(new ChangeListener[java.lang.Boolean] {
      override def changed(o: ObservableValue[? <: java.lang.Boolean], was: java.lang.Boolean, now: java.lang.Boolean): Unit = if (!now) f()
    })
    case _ => ()
  }
  /** Enter in a text field. */
  def onInputAction(f: () => Unit): Unit = if (Hop.needed(this)) Hop(() => onInputAction(f)) else fx match {
    case field: TextField => field.addEventHandler(javafx.event.ActionEvent.ACTION, (_: javafx.event.ActionEvent) => f())
    case _ => ()
  }
  /** All of what a text field holds chosen, so what is typed next replaces it. */
  def selectAllInput(): Unit = if (Hop.needed(this)) Hop(() => selectAllInput()) else fx match {
    case field: TextInputControl => field.selectAll()
    case _ => ()
  }
  /** All of what a text field holds chosen as it takes the keyboard, or not (`SelectOnFocus`). */
  def setSelectOnFocus(on: Boolean): Unit = if (Hop.needed(this)) Hop(() => setSelectOnFocus(on)) else fx match {
    case field: TextInputControl =>
      if (selecting == null && on) selecting = new SelectOnFocus(field)
      if (selecting != null) selecting.on = on
    case _ => ()
  }
  private var selecting: SelectOnFocus = null
  /** Whether an input method is composing words in the field: JavaFX does not say, so never. */
  def inputComposing(): Boolean = false
  /** Where a text field's caret is, in characters from the start. */
  def getCaret(): Int = fx match {
    case field: TextInputControl => field.getCaretPosition
    case _ => 0
  }
  /** A text field's caret put at `at`, nothing chosen. */
  def setCaret(at: Int): Unit = if (Hop.needed(this)) Hop(() => setCaret(at)) else fx match {
    case field: TextInputControl => field.positionCaret(at)
    case _ => ()
  }
  /** Where what is chosen in a text field starts and ends, in characters: the caret, both, where nothing is. */
  def getSelectionStart(): Int = fx match {
    case field: TextInputControl => field.getSelection.getStart
    case _ => 0
  }
  def getSelectionEnd(): Int = fx match {
    case field: TextInputControl => field.getSelection.getEnd
    case _ => 0
  }
  /** `start` to `end` chosen in a text field. */
  def setSelection(start: Int, end: Int): Unit = if (Hop.needed(this)) Hop(() => setSelection(start, end)) else fx match {
    case field: TextInputControl => field.selectRange(start, end)
    case _ => ()
  }
  /** `start` to `end` replaced by `words`, which the field's undo takes back as it does typing; the caret after them. */
  def replaceInput(start: Int, end: Int, words: String): Unit = if (Hop.needed(this)) Hop(() => replaceInput(start, end, words)) else fx match {
    case field: TextInputControl =>
      field.replaceText(start, end, words)
      field.positionCaret(start + words.length)
    case _ => ()
  }
  /** What is chosen in a text field, told as it changes, once for each change. */
  def onSelection(f: (Int, Int) => Unit): Unit = if (Hop.needed(this)) Hop(() => onSelection(f)) else fx match {
    case field: TextInputControl =>
      field.selectionProperty.addListener(new ChangeListener[javafx.scene.control.IndexRange] {
        override def changed(o: ObservableValue[? <: javafx.scene.control.IndexRange], was: javafx.scene.control.IndexRange,
                             now: javafx.scene.control.IndexRange): Unit = f(now.getStart, now.getEnd)
      })
    case _ => ()
  }
  /** An embed whose guest paints its ground itself (`Embed.groundByGuest`): nothing to change, its page's clear parts
    * show what is behind already. */
  def setGroundByGuest(on: Boolean): Unit = ()
  /** Put up over everything as a dialog (`Modal`): JavaFX has no word for it, and what is under it is passed over (`setReaderHidden`). */
  def setModal(on: Boolean): Unit = ()
  /** Passed over by a screen reader, with all it holds (under a dialog): left out of the children of what holds it as
    * JavaFX gives them to a reader (`Related`), which walks the tree by them; what is at a point is still JavaFX's own
    * pick, which a dialog's sheet covers. */
  def setReaderHidden(hidden: Boolean): Unit = if (Hop.needed(this)) Hop(() => setReaderHidden(hidden)) else fx match {
    case r: Related if r.readerHidden != hidden =>
      r.readerHidden = hidden
      val holder = fx.getParent
      if (holder != null) holder.notifyAccessibleAttributeChanged(javafx.scene.AccessibleAttribute.CHILDREN)
    case _ => ()
  }
  /** What shows its name on the screen: its accessible attribute `LABELED_BY` (`Related`), macOS's title element and,
    * where it has no name of its own (a field never has one there), the name Windows gives it. */
  def setLabelledBy(label: Option[RenderNode]): Unit = if (Hop.needed(this)) Hop(() => setLabelledBy(label)) else fx match {
    case r: Related => r.labeller = label.map(_.fx).orNull
    case _ => ()
  }
  /** What shows its description on the screen: JavaFX has no relation for one, so its words are said after its own
    * help text (`Related`). */
  def setDescribedBy(by: Option[RenderNode]): Unit = if (Hop.needed(this)) Hop(() => setDescribedBy(by)) else fx match {
    case r: Related => r.describer = by.map(_.fx).orNull
    case _ => ()
  }
  /** Out of use, or back in it: a text field keeps its words but takes no typing. Nothing reads the nodes' roles here
    * (`setSemantics`), so there is nothing to tell. */
  def setDisabled(disabled: Boolean): Unit = if (Hop.needed(this)) Hop(() => setDisabled(disabled)) else fx match {
    case field: TextInputControl =>
      fieldDisabled = disabled
      field.setEditable(!disabled && !fieldReadOnly)
    case _ =>
      // said in its help text, since disabling the node would keep the pointer from it too
      outOfUse = disabled
      sayHelp()
  }
  /** Read-only, or editable again: a text field shows its words, which can be chosen and copied, but takes no typing
    * or paste, and looks as it did (not editable, which JavaFX tells a screen reader, rather than disabled). */
  def setReadOnly(on: Boolean): Unit = if (Hop.needed(this)) Hop(() => setReadOnly(on)) else fx match {
    case field: TextInputControl =>
      fieldReadOnly = on
      field.setEditable(!on && !fieldDisabled)
    case _ => ()
  }
  /** Whether a box of lines keeps a scroll its words cannot take while they overflow (`ScrollChain.Contain`), rather than
    * passing it on to the page (`PastingTextArea`). */
  /** A box of lines' words' height as its field lays them out (Qt's alone): never told here, where a TextView measures
    * them as JavaFX's field draws them. */
  def onWordsHeight(f: Double => Unit): Unit = ()
  /** Where a box of lines' caret is in its box, the top and the height of its line (its words' scroll taken), from its
    * skin's caret; (0, 0) for anything else, or before it has a skin. Its words follow the caret themselves as it is
    * typed, so `show` asks nothing more. */
  def caretLine(show: Boolean): (Double, Double) = fx match {
    case a: javafx.scene.control.TextArea => a.getSkin match {
      case s: javafx.scene.control.skin.TextAreaSkin =>
        val b = s.getCaretBounds
        if (b == null || b.isEmpty) (0.0, 0.0) else (b.getMinY, b.getHeight)
      case _ => (0.0, 0.0)
    }
    case _ => (0.0, 0.0)
  }

  def setScrollContained(on: Boolean): Unit = if (Hop.needed(this)) Hop(() => setScrollContained(on)) else fx match {
    case a: PastingTextArea => a.contained = on
    case _ => ()
  }
  private var fieldDisabled: Boolean = false
  private var fieldReadOnly: Boolean = false
  /** Give a text field the keyboard, or take it back to the window. */
  def focusInput(on: Boolean): Unit = if (Hop.needed(this)) Hop(() => focusInput(on)) else fx match {
    case field: TextInputControl =>
      if (on && !field.isFocused) field.requestFocus()
      else if (!on && field.isFocused) Host.root.requestFocus()
    case _ => ()
  }

  /** The picture in one colour, its transparency kept (the colour blended over it, atop), or as it is for `""`. */
  def setTint(hex: String): Unit = if (Hop.needed(this)) Hop(() => setTint(hex)) else fx.setEffect(
    if (hex.isEmpty) null
    else new javafx.scene.effect.Blend(javafx.scene.effect.BlendMode.SRC_ATOP, null,
      new javafx.scene.effect.ColorInput(0, 0, 8192, 8192, Color.web(hex))))

  /** The picture the view draws, or none (which lets the one it was drawing go). One JavaFX reads is shown once it
    * has loaded, a GIF that moves by its first frame until it is played (`setImagePlaying`), and an SVG once it is
    * drawn (`Host.imageThen`), at the view's size times the screen's density. */
  def setImageSource(uri: String): Unit = if (Hop.needed(this)) Hop(() => setImageSource(uri)) else fx match {
    case i: ImageView =>
      pictured.ask(uri)
      // (what moved stops, at the frame it is at while it is still drawn)
      if (player != null) {
        player.play(false)
        tellMoves(false)
      }
      if (uri.isEmpty) {
        i.setImage(null)
        player = null
      }
      // (one drawn stays until the next has come, and where it fails)
      else Host.imageThen(uri)(image =>
        if (drawn.came(uri, image != null && !image.isError)) {
          if (!(image eq i.getImage)) i.setImage(image)
          sharpen(i)
          if (player != null) player.play(false)
          player = image match {
            case still: MovingStill => new GifPlayer(i, still)
            case _ => null
          }
          moved()
        }
        else if (drawn.source == uri) moved())
    case _ => ()
  }
  // what plays its picture, where that moves (a GIF), whether it is to, and who hears whether it does and what they were
  // told
  private[render] var player: GifPlayer = null
  private var imagePlaying = false
  private var movesHeard: Boolean => Unit = null
  private var movesTold = false
  // the picture it draws played, where it is to be, and whether it moves told
  private def moved(): Unit = {
    if (player != null) player.play(imagePlaying)
    tellMoves(player != null)
  }
  private def tellMoves(on: Boolean): Unit = if (on != movesTold) {
    movesTold = on
    if (movesHeard != null) movesHeard(on)
  }
  /** Whether its picture moves, where it is one that does (`GifPlayer`): off until told, and stopped at the frame it is
    * at, to go on from there. */
  def setImagePlaying(on: Boolean): Unit = if (Hop.needed(this)) Hop(() => setImagePlaying(on)) else {
    imagePlaying = on
    if (player != null && movesTold) player.play(on)
  }
  /** Whether its picture is smoothed as it is drawn larger than it is, or each of its pixels a square: asked of JavaFX,
    * which smooths it either way (its NGImageView leaves the flag unread). */
  def setImageSmooth(on: Boolean): Unit = if (Hop.needed(this)) Hop(() => setImageSmooth(on)) else fx match {
    case i: ImageView => i.setSmooth(on)
    case _ => ()
  }
  /** `f` told whether its picture is one that moves (a GIF of more than one frame): now, as one that does comes, and as
    * another is asked for in its place. */
  def hearImageMoves(f: Boolean => Unit): Unit = if (Hop.needed(this)) Hop(() => hearImageMoves(f)) else {
    movesHeard = f
    f(movesTold)
  }
  // the picture it was asked for last, and whether it is drawn: made with the first
  private var drawn: everyui.image.PictureDrawn = null
  private def pictured: everyui.image.PictureDrawn = {
    if (drawn == null) drawn = new everyui.image.PictureDrawn
    drawn
  }
  /** `f` told whether the picture asked for last is drawn (`setImageSource`), as it comes or fails: (true, false), or
    * (false, whether the one before it still is). `unhearImage` tells nobody any more. */
  def hearImage(f: (Boolean, Boolean) => Unit): Unit = pictured.hear(f)
  def unhearImage(): Unit = if (drawn != null) drawn.hear(null)
  /** Whether the picture asked for last is still on its way, and nothing drawn meanwhile. */
  def imageComing(): Boolean = drawn != null && drawn.coming
  // an SVG drawn again where the view shows it larger than it was drawn
  private def sharpen(i: ImageView): Unit = if (drawn != null && drawn.source.nonEmpty)
    Host.sharper(drawn.source, explicitWidth, explicitHeight)
    .foreach(image => if (!(image eq i.getImage)) i.setImage(image))

  // JavaFX Media takes no request headers: what it is given is an address and nothing else
  def setMediaHeaders(headers: Map[String, String]): Unit = ()
  // of a server held to a key, which a video is refused from here, and of a player that cannot be told
  def setMediaReaches(reaches: Option[String => Boolean]): Unit = ()
  def setMediaRetries(on: Boolean): Unit = ()
  /** A site-absolute path is the app's own file, or its server's where it has none (`Host.address`). */
  def setMediaSource(url: String): Unit = if (Hop.offThread) Hop(() => setMediaSource(url)) else media.foreach(_.setSource(Host.address(url)))
  def setMediaStart(seconds: Double): Unit = if (Hop.offThread) Hop(() => setMediaStart(seconds)) else media.foreach(_.setStart(seconds))
  def setMediaSidecars(sidecars: List[everyui.component.MediaSidecar]): Unit = ()
  def setMediaPlaying(playing: Boolean): Unit = if (Hop.offThread) Hop(() => setMediaPlaying(playing)) else media.foreach(_.setPlaying(playing))
  def setMediaLoop(loop: Boolean): Unit = if (Hop.offThread) Hop(() => setMediaLoop(loop)) else media.foreach(_.setLoop(loop))
  def setMediaMuted(muted: Boolean): Unit = if (Hop.offThread) Hop(() => setMediaMuted(muted)) else media.foreach(_.setMuted(muted))
  def setMediaVolume(volume: Double): Unit = if (Hop.offThread) Hop(() => setMediaVolume(volume)) else media.foreach(_.setVolume(volume))
  def setMediaRate(rate: Double): Unit = if (Hop.offThread) Hop(() => setMediaRate(rate)) else media.foreach(_.setRate(rate))
  def mediaRates(): Boolean = true
  /** Whether the media has enough in hand to play to its end without stopping (`Backdrop`): said once it plays here. */
  def mediaPlaysThrough(): Boolean = true
  // JavaFX hands over no samples to fold: its own downmix, at its own centre
  def setMediaCenterMix(db: Double): Unit = ()
  def mediaCenterMixes(): Boolean = false
  def mediaCenterMixing(): Boolean = false
  def setMediaAids(clarity: Double, night: Double): Unit = ()
  def mediaAidsSupported(): Boolean = false
  def mediaAidsHeard(): Boolean = false
  // neither what it holds nor what it waits for can be told here
  def setMediaBuffering(named: String): Unit = ()
  // nowhere of its own to keep a clip: every one is fetched as it plays
  def setMediaCached(cached: Boolean): Unit = ()
  // it does not say whether it is waiting; the playhead standing still is what tells a viewer
  def mediaBuffering(): Boolean = false
  // nothing here counts what the link is carrying
  def mediaBandwidth(): Long = 0L
  def mediaSize(): (Double, Double) = media.map(_.size()).getOrElse((0.0, 0.0))
  /** The words on screen: "" here, where the platform has no text to hand over. */
  def mediaCues(): String = ""
  def mediaCueList(): List[everyui.component.MediaCue] = Nil
  // JavaFX retries nothing it will say
  def mediaRetry(): Option[everyui.component.MediaRetry] = None
  // nothing here shows what is playing, or hears it
  def setNowPlaying(about: everyui.component.NowPlaying): Unit = ()
  def setMediaSpectrum(on: Boolean): Unit = ()
  def mediaBands(): List[Double] = Nil
  /** Whether it plays on in a corner of the screen while the app shows something else: never of a player here. */
  def mediaInCorner(): Boolean = false

  // ---- a page of the web ----
  def setWebSource(url: String): Unit = ()
  def setWebAgent(agent: String): Unit = ()
  def setWebSandbox(flags: Option[Set[String]]): Unit = ()
  def setWebClear(clear: Boolean): Unit = ()
  def runWebScript(script: String): Unit = ()
  def onWebMessage(f: String => Unit): Unit = ()
  def setWebHearSandboxed(on: Boolean): Unit = ()
  def askWeb(id: Int, request: String): Boolean = false
  def onWebReply(f: (Int, String) => Unit): Unit = ()
  def onWebFrameMessage(f: Option[(String, String) => Unit]): Unit = ()
  // a download from the page (WebView.onDownload): no engine shows a page here
  def onWebDownload(f: everyui.component.WebDownload => Unit): Unit = ()
  // what the page shows, told as it comes (WebView.painted, loaded), and the ground behind it: no engine here to tell
  // or draw it, so the view takes both as true at once
  def webReportsLoads(): Boolean = false
  def onWebPainted(f: () => Unit): Unit = ()
  def onWebLoaded(f: () => Unit): Unit = ()
  def setWebGround(ground: everyui.Color): Unit = ()
  // where the page has gone, what it may go to, a profile of its own (WebView.address, stopAt, fresh): no engine here
  def onWebAddress(f: String => Unit): Unit = ()
  // whether its page has the keyboard (WebView.focusedPage): no page here to have it (an embed's guest says its own,
  // onEmbedFocus)
  def onWebFocus(f: () => Unit): Unit = ()
  def webHasFocus(): Boolean = false
  // nor to be given it (WebView.focusPage)
  def webTakesFocus(): Boolean = false
  def focusWeb(on: Boolean): Unit = ()
  def setWebStopAt(f: Option[String => Boolean]): Unit = ()
  def setWebFresh(on: Boolean, refused: String => Unit): Unit = ()
  // ---- a rich document's editing surface: none here yet (Platform.richEditing); the editor edits its Markdown ----
  def setRichDoc(doc: everyui.rich.RichDoc, selection: everyui.rich.RichRange): Unit = ()
  def setRichLook(look: everyui.rich.RichLook, placeholder: String, readOnly: Boolean): Unit = ()
  def setRichGhost(at: everyui.rich.RichPos, lines: List[String]): Unit = ()
  def onRichInput(f: everyui.rich.RichInput => Unit): Unit = ()
  def onRichKeys(f: everyui.event.KeyEvent => Boolean): Unit = ()
  def onRichHeight(f: Double => Unit): Unit = ()
  def focusRich(selection: everyui.rich.RichRange): Unit = ()
  def richSelection(): Option[everyui.rich.RichRange] = None
  def releaseWeb(): Unit = ()

  // ---- an embed (everyui.component.Embed, Nodes.embed): a web guest in a web view of its own, where JavaFX's web
  // view is on the classpath (WebGuest) ----
  private[render] var guest: Option[WebGuest] = None
  def embedId(): String = guest.map(_.id).getOrElse("")
  def embedRuntime(): String = guest.map(_.id).getOrElse("")
  def embedSend(message: String): Unit = if (Hop.offThread) Hop(() => embedSend(message)) else guest.foreach(_.send(message))
  def onEmbedMessage(f: String => Unit): Unit = if (Hop.offThread) Hop(() => onEmbedMessage(f)) else guest.foreach(_.hear(f))
  def focusEmbed(on: Boolean): Unit = if (Hop.offThread) Hop(() => focusEmbed(on)) else guest.foreach(_.focus(on))
  def onEmbedFocus(f: Boolean => Unit): Unit = if (Hop.offThread) Hop(() => onEmbedFocus(f)) else guest.foreach(_.onFocus(f))
  def releaseEmbed(): Unit = if (Hop.offThread) Hop(() => releaseEmbed()) else {
    guest.foreach(_.release())
    guest = None
  }

  /** What to hear and read this in: nothing here, where the platform chooses its own tracks. */
  def setMediaLanguages(audio: String, text: String): Unit = ()

  def mediaTracks(): List[everyui.component.MediaTrack] = media.map(_.tracks()).getOrElse(Nil)
  /** What was decoded: nothing this player says; and its last failure. */
  def mediaDiagnostics(): everyui.component.MediaDiagnostics =
    everyui.component.MediaDiagnostics(failure = media.map(_.failure).getOrElse(""))
  // JavaFX lists its tracks but will not switch between them
  def selectMediaTrack(kind: String, id: String): Unit = ()
  def setMediaText(choice: everyui.component.TextChoice): Unit = ()
  def setMediaCover(cover: Boolean): Unit = if (Hop.offThread) Hop(() => setMediaCover(cover)) else media.foreach(_.setCover(cover))
  def setMediaDirect(direct: Boolean): Unit = ()
  // an effect (AudioPlayer.effect) plays here as any sound does, mixed with the rest
  def setMediaEffect(effect: Boolean): Unit = ()
  def getMediaPosition(): Double = media.map(_.position()).getOrElse(0.0)
  def getMediaDuration(): Double = media.map(_.duration()).getOrElse(0.0)
  def seekMedia(seconds: Double): Unit = if (Hop.offThread) Hop(() => seekMedia(seconds)) else media.foreach(_.seek(seconds))
  def onMediaEvent(f: String => Unit): Unit = if (Hop.offThread) Hop(() => onMediaEvent(f)) else media.foreach(_.onEvent(f))
  def releaseMedia(): Unit = if (Hop.offThread) Hop(() => releaseMedia()) else media.foreach(_.release())

  /** A `Text` is placed by its baseline: put that where the shared line box has it, rounded to the screen's pixels as a
    * browser rounds it (`Face.webBaseline`), so words sit where the web draws them (`Face.baseline`, unrounded, was up
    * to a pixel and a quarter off it). The system's face, which is no bundled one, is rounded from its own ascent and
    * descent, as Qt's layer rounds every face from its line's. */
  private def placeY(): Unit = fx match {
    case t: Text =>
      val ratio = Host.outputScale()
      fx.setLayoutY(top + (if (fontFamily.nonEmpty) face.webBaseline(fontSize, ratio) else {
        val (ascent, descent) = Host.metrics(t.getFont)
        Face.webBaseline(ascent, descent, face.lineHeight(fontSize), ratio, system = true)
      }))
    case _ => fx.setLayoutY(top)
  }

  /** Placed again for a screen of another number of pixels to the pixel (`Host.rescreened`). */
  private[render] def rescreened(): Unit = placeY()
}

object RenderNode {
  /** A track's keys sampled 30 times a second, straight between them, each held until the next (a small node's motion). */
  private[render] def stepped(keys: List[everyui.motion.Keyframe], seconds: Double): List[everyui.motion.Keyframe] =
    if (keys.isEmpty) keys
    else {
      val sorted = keys.sortBy(_.at)
      val n = math.max(1, math.round(seconds * 30.0).toInt)
      (0 to n).toList.map { i =>
        val f = i.toDouble / n
        sorted.indexWhere(_.at >= f) match {
          case -1 => everyui.motion.Keyframe(f, sorted.last.a, sorted.last.b)
          case 0 => everyui.motion.Keyframe(f, sorted.head.a, sorted.head.b)
          case j =>
            val (p, q) = (sorted(j - 1), sorted(j))
            val t = if (q.at > p.at) (f - p.at) / (q.at - p.at) else 1.0
            everyui.motion.Keyframe(f, p.a + (q.a - p.a) * t, p.b + (q.b - p.b) * t)
        }
      }
    }

  /** How an edge is drawn round a box with corners of `radius`, `width` wide: solid; and, round corners at least half as
    * wide as the edge, its line's joins round. JavaFX strokes an edge as a line along its middle, a rounded box's from
    * the middle of its left side, and joins the line's ends there with a mitre: where a side is no longer than its
    * corners make it (a circle's, a pill's ends) the side's piece of the line has no length, so no direction, and the
    * mitre stood out square below the middle of the left side, as far as the edge is wide (a notch at the left of every
    * pie a Ring draws, its edge as wide as its radius). A round join keeps within the edge wherever the line's own
    * corners are round, as they are while the box's are at least half as wide as the edge; elsewhere its corners are
    * square and a mitre draws them. */
  def edgeStyle(radius: Double, width: Double): BorderStrokeStyle =
    if (radius > 0.0 && radius >= width / 2.0) roundEdge else BorderStrokeStyle.SOLID
  private lazy val roundEdge = new BorderStrokeStyle(javafx.scene.shape.StrokeType.INSIDE,
    javafx.scene.shape.StrokeLineJoin.ROUND, javafx.scene.shape.StrokeLineCap.BUTT, 10.0, 0.0, null)

  /** An EveryUI colour as JavaFX paints with it. */
  def paintOf(c: everyui.Color): Color = Color.rgb(c.redInt, c.greenInt, c.blueInt, c.alpha)

  /** The one thread that does [[Platform.offThread]]'s work, so what it does never holds up the FX thread. */
  lazy val work: java.util.concurrent.ExecutorService =
    java.util.concurrent.Executors.newSingleThreadExecutor(r => {
      val thread = new Thread(r, "everyui-work")
      thread.setDaemon(true)
      thread
    })

  /** A JavaFX paint for `everyui.Gradient`'s encoding, across the box by a CSS angle; none for `""`. */
  def linearGradient(angle: Double, stops: String): Option[Paint] = if (stops.isEmpty) None else {
    val radians = math.toRadians(angle)
    val dx = math.sin(radians) / 2.0
    val dy = -math.cos(radians) / 2.0
    val list = everyui.Gradient.decode(stops).map { case (hex, at) => new Stop(at, Color.web(hex)) }
    Some(new LinearGradient(0.5 - dx, 0.5 - dy, 0.5 + dx, 0.5 + dy, true, CycleMethod.NO_CYCLE, list*))
  }

  /** What a box of lines draws inside itself, taken away as a field's own box is (`fieldStyle` reaches only the
    * control): the white page under the words, and the padding around them, which the component keeps itself. */
  lazy val areaSheet: String = "data:text/css;base64," + java.util.Base64.getEncoder.encodeToString((
    ".text-area .content, .text-area .scroll-pane, .text-area .scroll-pane .viewport, .text-area:readonly .content " +
      "{ -fx-background-color: transparent; } " +
      ".text-area .content, .text-area .scroll-pane { -fx-padding: 0; -fx-background-insets: 0; } " +
      ".text-area .scroll-bar, .text-area .corner { -fx-background-color: transparent; -fx-pref-width: 8; } " +
      ".text-area .scroll-bar .thumb { -fx-background-color: rgba(128, 128, 128, 0.45); -fx-background-radius: 4; } " +
      ".text-area .increment-button, .text-area .decrement-button, .text-area .increment-arrow, " +
      ".text-area .decrement-arrow { -fx-padding: 0; -fx-background-color: transparent; }" +
      // a tab's stops, by the class `setTabSize` gives it (code's): justified, which with no width to wrap at is as
      // left, as JavaFX keeps the lines of a left-aligned text node with its words and face in a store of its own, their
      // tabs as they were first laid out, and a change of stops reached nothing; its lines as tall as a text node's, as
      // the box is measured by one (TextArea), rather than a little taller about their middles
      (1 to 16).map(n => " .text-area.tabs-" + n + " .text { -fx-tab-size: " + n +
        "; -fx-text-alignment: justify; -fx-bounds-type: logical; }").mkString).getBytes("UTF-8"))

  /** A text field drawn by the component around it: no box of its own, the caret and the words in `hex`. */
  def fieldStyle(hex: String): String =
    "-fx-background-color: transparent; -fx-background-insets: 0; -fx-padding: 0; -fx-text-fill: " + hex +
      "; -fx-prompt-text-fill: derive(" + hex + ", -40%); -fx-highlight-fill: derive(" + hex + ", -60%); -fx-highlight-text-fill: " + hex + ";"

  /** JavaFX's nearest role to an ARIA role (`Semantics`, not empty); a landmark or a region, which JavaFX has none
    * of, is a parent node. */
  def accessibleRole(role: String): javafx.scene.AccessibleRole = {
    import javafx.scene.AccessibleRole.*
    role match {
      case "button" => BUTTON
      case "link" => HYPERLINK
      case "heading" => TEXT
      case "img" => IMAGE_VIEW
      case "list" | "listbox" => LIST_VIEW
      case "listitem" | "option" => LIST_ITEM
      case "tree" => TREE_VIEW
      case "treeitem" => TREE_ITEM
      case "grid" => TABLE_VIEW
      case "slider" => SLIDER
      case "switch" => TOGGLE_BUTTON
      case "checkbox" => CHECK_BOX
      case "radio" => RADIO_BUTTON
      case "tab" => TAB_ITEM
      case "tablist" => TAB_PANE
      case "menu" => CONTEXT_MENU
      case "menuitem" => MENU_ITEM
      case "menuitemcheckbox" => CHECK_MENU_ITEM
      case "combobox" => COMBO_BOX
      case "row" => TABLE_ROW
      case "progressbar" => PROGRESS_INDICATOR
      case "status" | "text" => TEXT
      case _ => PARENT
    }
  }
}

/** What the launcher (everyui.desktop.Desktop) hands the backend: the scene, its root, and how it was run. */
object Host {
  /** The app's name: the window's title, and where its settings are kept. */
  var app: String = "EveryUI"
  /** Whether the window reads right to left, and every text node that follows it (held weakly). A text node is made on
    * whatever thread makes it (a row built on a worker, `Hop`), so the set is locked: two threads adding at once broke
    * its table, and the next walk over it (`setDirection`) went round it for good, the FX thread with it. */
  var rtl: Boolean = false
  val aligned: java.util.Set[RenderNode] = java.util.Collections.synchronizedSet(
    java.util.Collections.newSetFromMap(new java.util.WeakHashMap[RenderNode, java.lang.Boolean]()))

  /** The path the window acting is at: `--path=` to start somewhere, then wherever it last pushed (`FxWindow`). */
  def path: String = FxWindow.current.facts.path
  def path_=(p: String): Unit = FxWindow.current.facts.path = p
  /** The paths it has been at (`Platform.pushPath`), from the one it started at: made when it is first asked for. */
  private[everyui] def history: everyui.app.PathHistory = FxWindow.current.facts.history
  private[everyui] def history_=(h: everyui.app.PathHistory): Unit = FxWindow.current.facts.history = h
  private[everyui] def paths: everyui.app.PathHistory = FxWindow.current.facts.paths
  /** The window acting's scene (`FxWindow`). */
  def scene: Scene = FxWindow.current.scene
  def scene_=(s: Scene): Unit = FxWindow.current.scene = s
  /** The screen's pixels to each of the window's (2 on a HiDPI display): the window's output scale, the primary
    * screen's before it has one. */
  def outputScale(): Double = {
    val window = if (scene != null) scene.getWindow else null
    val scale = if (window != null) window.getOutputScaleY else javafx.stage.Screen.getPrimary.getOutputScaleY
    if (scale > 0.0) scale else 1.0
  }

  /** The window moved to a screen of another number of pixels to the pixel: every text node's baseline placed again,
    * rounded to its pixels (`Face.webBaseline`). */
  def rescreened(): Unit = if (Hop.offThread) Hop(() => rescreened()) else {
    val nodes = Host.aligned.synchronized(new java.util.ArrayList[RenderNode](Host.aligned))
    nodes.forEach(_.rescreened())
  }

  // each font's ascent and descent, as a line of it is laid out here, by its name and size
  private val fontMetrics = mutable.Map.empty[(String, Double), (Double, Double)]
  private lazy val metricsProbe = {
    val t = new Text("Hg")
    t.setTextOrigin(VPos.BASELINE)
    t
  }

  /** `font`'s ascent and descent, in pixels: the box JavaFX lays a line of it out in, about its baseline. */
  def metrics(font: Font): (Double, Double) = fontMetrics.synchronized {
    // (locked: a text node is made, and placed, on whatever thread makes it)
    fontMetrics.getOrElseUpdate((font.getName, font.getSize), {
      metricsProbe.setFont(font)
      val bounds = metricsProbe.getLayoutBounds
      (-bounds.getMinY, bounds.getMaxY)
    })
  }
  /** The window acting's scene's root, the render root `everyui.ui` is made over (`FxWindow`). */
  def root: Pane = FxWindow.current.root
  def root_=(p: Pane): Unit = FxWindow.current.root = p
  var assets: File = new File("assets")
  var freeze: Double = -1.0
  var screenshot: String = ""
  /** Every `--name=value` on the command line. */
  var args: Map[String, String] = Map.empty

  private val fontNames = mutable.Map.empty[String, String]
  /** The pictures loaded so far, the ones wanted longest ago first, and how much they take between them. */
  private val images = mutable.LinkedHashMap.empty[String, Image]
  private var imageBytes = 0L
  private val imageBudget = 192L * 1024L * 1024L

  /** A bundled face at `size`. JavaFX registers a font file by loading it once; after that it is found by name. Asked
    * on any thread that makes text (a worker building a row), so the names are locked. */
  def font(face: Face, size: Double): Font = {
    val name = fontNames.synchronized(fontNames.getOrElseUpdate(face.file, {
      val loaded = loadFace(face.file, size)
      FontWeights.forget()
      loaded.getName
    }))
    new Font(name, size)
  }

  /** Where EveryUI's own faces are on the classpath: the backend's jar carries them (build.sbt's fontResources). */
  private[everyui] val faceResources: String = "everyui/fonts/"

  /** The face file `file` loaded at `size`: from `assets/fonts/` where it is there (an app's own faces, or EveryUI's
    * copied out beside them), else from the classpath (`faceResources`), so an app with no assets beside it (a tray, a
    * single native executable, a working directory elsewhere) still draws EveryUI's. Found in neither, an
    * IllegalStateException naming both places looked. */
  private[everyui] def loadFace(file: String, size: Double): Font = {
    val onDisk = new File(assets, "fonts/" + file)
    val fromDisk = if (onDisk.isFile) Font.loadFont(onDisk.toURI.toString, size) else null
    if (fromDisk != null) fromDisk
    else {
      val resource = faceResources + file
      val in = getClass.getClassLoader.getResourceAsStream(resource)
      val fromClasspath = if (in == null) null else try Font.loadFont(in, size) finally in.close()
      if (fromClasspath == null) {
        throw new IllegalStateException("could not load font " + file + ": not at " + onDisk.getAbsolutePath +
          " nor on the classpath as " + resource)
      }
      fromClasspath
    }
  }

  /** An image by URI, cached (the longest-unwanted let go of once they come to more than the budget: an app that
    * shows thousands of them over an evening kept every one), and one from the network loads in the background. What
    * a view is drawing stays whole — letting go here only drops this hold on it. */
  def image(uri: String): Image = images.remove(uri) match {
    case Some(had) if !had.isError =>
      images.put(uri, had)
      had
    case failed =>
      // one that failed is not kept: asked for again (`everyui.image.PictureLoad`), it is loaded again, where it was
      // answered with the failure until it was the longest unwanted
      failed.foreach(had => imageBytes -= bytesOf(had))
      val at = address(uri)
      // an address that cannot be had is a picture that failed (isError), never an exception out of what asked for it
      val loaded = try gifAt(at).orElse(HeldBytes(at).map(held => new Image(new java.io.ByteArrayInputStream(held._2))))
        .getOrElse(new Image(at, at.startsWith("http")))
      catch {
        case t: IllegalArgumentException =>
          // (the address as a log shows it, in JavaFX's words too: LoggedAddress)
          val said = Option(t.getMessage).getOrElse("").replace(at, LoggedAddress(at)).replace(uri, LoggedAddress(uri))
          Platform.log("image: " + LoggedAddress(uri) + " cannot be loaded (" + said + ")")
          new Image(new java.io.ByteArrayInputStream(Array.emptyByteArray))
      }
      hold(uri, loaded)
      loaded
  }

  // `image` kept as the one at `uri`, the longest unwanted let go of past the budget
  private def hold(uri: String, image: Image): Unit = {
    images.remove(uri).foreach(had => imageBytes -= bytesOf(had))
    images.put(uri, image)
    imageBytes += bytesOf(image)
    while (imageBytes > imageBudget && images.size > 1) {
      val oldest = images.head
      images.remove(oldest._1)
      imageBytes -= bytesOf(oldest._2)
    }
  }

  // a GIF that moves whose bytes are at hand (in memory, in its address, a file's), by its first frame, never handed to
  // JavaFX, which would play it by itself, every frame of it decoded; None for anything else
  private def gifAt(at: String): Option[MovingStill] = {
    val bytes =
      if (HeldBytes.is(at)) HeldBytes(at).map(_._2)
      else if (at.startsWith("data:image/gif")) DataAddress(at).map(_._2)
      else if (at.startsWith("file:")) gifFile(at)
      else None
    bytes.flatMap(MovingStill.of)
  }
  // the bytes of the file at `at` where its first ones are a GIF's
  private def gifFile(at: String): Option[Array[Byte]] =
    try {
      val in = java.nio.file.Files.newInputStream(java.nio.file.Path.of(new java.net.URI(at)))
      try {
        val head = in.readNBytes(6)
        if (GifFile.is(head)) Some(head ++ in.readAllBytes()) else None
      } finally in.close()
    } catch {
      // (what JavaFX's own reader makes of it says what is wrong)
      case _: java.io.IOException | _: IllegalArgumentException | _: java.net.URISyntaxException |
        _: java.nio.file.FileSystemNotFoundException => None
    }

  /** The picture at `uri` no longer cached: its source is gone (`FileAccess.release`), so none will ask for it again. */
  def forgetImage(uri: String): Unit = {
    images.remove(uri).foreach(had => imageBytes -= bytesOf(had))
    svgs.remove(uri)
    notSvg -= uri
  }

  /** Whether `t`, what a picture failed with, says it is not there: the JDK's HTTP connection throws a
    * FileNotFoundException for a 404 or a 410 (any other status is an IOException of its own), as a file: address
    * does for no such file. Looked for among its causes, JavaFX's loader wrapping what it caught. */
  def notThere(t: Throwable): Boolean = {
    var at = t
    var depth = 0
    var found = false
    while (!found && at != null && depth < 8) {
      found = at.isInstanceOf[java.io.FileNotFoundException] || at.isInstanceOf[java.nio.file.NoSuchFileException]
      at = if (at.getCause eq at) null else at.getCause
      depth += 1
    }
    found
  }

  /** The HTTP status `t`, or what it was caused by, says a server refused with (429, 403, 500): the JDK says it in its
    * exception's words alone ("Server returned HTTP response code: 429 for URL: ..."). None where it says none, as for a
    * 404 or a 410 (`notThere`), which it does not tell apart. */
  def refusal(t: Throwable): Option[Int] = {
    val words = "HTTP response code: "
    var at = t
    var depth = 0
    var found: Option[Int] = None
    while (found.isEmpty && at != null && depth < 8) {
      val said = Option(at.getMessage).getOrElse("")
      val from = said.indexOf(words)
      if (from >= 0) found = said.substring(from + words.length).takeWhile(_.isDigit).toIntOption
      at = if (at.getCause eq at) null else at.getCause
      depth += 1
    }
    found
  }

  private var memoryWatched = false

  /** Memory pressure heard from now on (`HeapWatch`: the JVM's tenured heap), said on the FX thread, and this
    * backend's caches let go at each (`dropCaches`). Once: as the desktop starts, and as the app first listens. */
  def watchMemory(): Unit = {
    val first = synchronized {
      val was = memoryWatched
      memoryWatched = true
      !was
    }
    if (first) {
      everyui.perf.MemoryPressures.cache(_ => dropCaches())
      HeapWatch.start(level => Platform.later(() => everyui.perf.MemoryPressures.press(level)))
    }
  }

  /** What this backend keeps that can be had again let go, as memory is short: the pictures loaded and the text runs'
    * pictures (each view drawing one keeps its own, and the next to ask loads it again), and the fonts' measures. On
    * the FX thread. */
  def dropCaches(): Unit = {
    images.clear()
    imageBytes = 0L
    RichFlow.forgetPictures()
    fontMetrics.synchronized(fontMetrics.clear())
  }

  /** Where `uri` is read from: a site-absolute path (`/api/portrait/3`) the app's own file under `assets` where there
    * is one, else the app's server's (`Platform.origin`) where it has one; anything else as it is. */
  def address(uri: String): String =
    if (!uri.startsWith("/") || uri.startsWith("//")) uri
    else {
      val packaged = new File(assets, uri.stripPrefix("/").takeWhile(c => c != '?' && c != '#'))
      val origin = Platform.origin()
      if (packaged.isFile || origin.isEmpty) packaged.toURI.toString else origin.stripSuffix("/") + uri
    }

  // as it will be held once it has loaded (nothing yet while it is on its way)
  // (and one that moves, its file's bytes)
  private def bytesOf(image: Image): Long = math.round(image.getWidth * image.getHeight * 4.0) + (image match {
    case still: MovingStill => still.file.bytes.length.toLong
    case _ => 0L
  })

  /** The SVGs read so far, by the address each was asked for at, each drawn again larger where a view shows it larger
    * than it was drawn (`sharper`); those still being read, and everyone waiting on each; and those found to be none. */
  private val svgs = mutable.Map.empty[String, VectorArt]
  private val reading = mutable.Map.empty[String, List[Image => Unit]]
  private val notSvg = mutable.Set.empty[String]

  /** Layout units to the screen's pixels: the size the app is drawn at (everyui.theme.UiScale) times the window's
    * output scale (2 on a HiDPI screen). */
  def density: Double = {
    val window = if (scene != null) scene.getWindow else null
    val output = if (window != null) window.getOutputScaleX else javafx.stage.Screen.getPrimary.getOutputScaleX
    everyui.theme.UiScale() * math.max(1.0, output)
  }

  /** The picture at `uri`, then `done` with it on the FX thread once it has come: at once where it is held, or is a
    * file of one JavaFX reads (PNG, JPEG, GIF, BMP), as it finishes loading otherwise. An SVG (by its address, or by
    * its first bytes once JavaFX has failed on it) is read as VectorArt and drawn on a canvas at its own size times
    * the screen's density (`svgPicture`). A GIF that moves comes as its first frame (`MovingStill`), read here rather than
    * by JavaFX. One that cannot be had or decoded comes failed (`isError`), and one that came but is neither is logged (`SvgImage.undecoded`). */
  def imageThen(uri: String)(done: Image => Unit): Unit =
    if (svgs.contains(uri) || reading.contains(uri) || SvgImage.named(address(uri)) && !notSvg.contains(uri))
      svgThen(uri, svg => if (svg != null) done(svg) else {
        val raster = image(uri)
        settled(raster, () => done(raster))
      })
    // (named a GIF and on the network: read here first, as JavaFX would play it by itself as soon as it had it)
    else if (namedGif(address(uri)) && !images.get(uri).exists(!_.isError)) gifThen(uri, () => rasterThen(uri, done))
    else rasterThen(uri, done)

  private def rasterThen(uri: String, done: Image => Unit): Unit = {
    val raster = image(uri)
    settled(raster, () =>
      if (playsItself(raster)) gifThen(uri, () => done(images.get(uri).filterNot(playsItself).getOrElse(stopped(uri, raster))))
      else if (!raster.isError || notSvg.contains(uri)) done(raster)
      else svgThen(uri, svg => done(if (svg != null) svg else raster)))
  }

  // whether JavaFX has made a picture that moves of `image`, which it plays by itself (one whose pixels it will not
  // give): from an address that did not say it was a GIF's
  private def playsItself(image: Image): Boolean =
    image.getProgress >= 1.0 && !image.isError && !image.isInstanceOf[javafx.scene.image.WritableImage] &&
      image.getPixelReader == null
  // `image`, whose file could not be had again to play it from, as it is now, still
  private def stopped(uri: String, image: Image): Image = {
    val params = new javafx.scene.SnapshotParameters
    params.setFill(Color.TRANSPARENT)
    val still = new ImageView(image).snapshot(params, null)
    hold(uri, still)
    still
  }
  private def namedGif(at: String): Boolean =
    at.startsWith("http") && at.takeWhile(c => c != '?' && c != '#').toLowerCase.endsWith(".gif")

  // the GIFs being read, and everyone waiting on each
  private val gifs = mutable.Map.empty[String, List[() => Unit]]
  // the picture at `uri` read and held (a GIF that moves by its first frame), then `done`, whether it could be or not:
  // read once however many ask, on a thread of its own from the network
  private def gifThen(uri: String, done: () => Unit): Unit =
    if (gifs.contains(uri)) gifs(uri) = done :: gifs(uri)
    else {
      gifs(uri) = List(done)
      val at = address(uri)
      def read(): Option[Image] =
        try fetch(at).map { case (_, bytes) =>
          MovingStill.of(bytes).getOrElse(new Image(new java.io.ByteArrayInputStream(bytes)))
        }.filterNot(_.isError)
        catch { case scala.util.control.NonFatal(_) => None }
      def finish(picture: Option[Image]): Unit = {
        picture.foreach(hold(uri, _))
        gifs.remove(uri).getOrElse(Nil).reverse.foreach(_())
      }
      if (at.startsWith("http")) {
        val thread = new Thread(() => {
          val picture = read()
          javafx.application.Platform.runLater(() => finish(picture))
        }, "everyui-gif-read")
        thread.setDaemon(true)
        thread.start()
      } else finish(read())
    }

  /** The size of the picture at `uri` as the app lays it out: an SVG's own (`VectorArt.natural`), anything else its
    * pixels. */
  def natural(uri: String, image: Image): (Double, Double) =
    svgs.get(uri).map(_.natural).getOrElse((image.getWidth, image.getHeight))

  /** The SVG at `uri` drawn at least as large as a view `wide` by `high` shows it, times the screen's density: the one
    * held where it is large enough, else drawn again and held in its place. None where `uri` is no SVG read. */
  def sharper(uri: String, wide: Double, high: Double): Option[Image] = svgs.get(uri).map { art =>
    val (w, h) = SvgImage.pixels(art, math.max(0.0, wide) * density, math.max(0.0, high) * density)
    images.get(uri) match {
      case Some(held) if held.getWidth >= w && held.getHeight >= h => held
      case _ => keepSvg(uri, art, w, h)
    }
  }

  /** `art` drawn in its own colours into a picture `w` by `h` pixels (clear where it draws nothing), on a canvas
    * through `FxArtPen`, then snapshotted. On the FX thread. */
  def svgPicture(art: VectorArt, w: Int, h: Int): Image = {
    val canvas = new javafx.scene.canvas.Canvas(w.toDouble, h.toDouble)
    art.paint(new FxArtPen(canvas.getGraphicsContext2D), w.toDouble, h.toDouble)
    val params = new javafx.scene.SnapshotParameters
    params.setFill(Color.TRANSPARENT)
    canvas.snapshot(params, null)
  }

  // `art` drawn `w` by `h` (at its own size times the density where that is larger) and held under `uri`
  private def keepSvg(uri: String, art: VectorArt, w: Int, h: Int): Image = {
    val (nw, nh) = art.natural
    val (bw, bh) = SvgImage.pixels(art, nw * density, nh * density)
    val picture = svgPicture(art, math.max(w, bw), math.max(h, bh))
    images.remove(uri).foreach(old => imageBytes -= bytesOf(old))
    images.put(uri, picture)
    imageBytes += bytesOf(picture)
    picture
  }

  // `f` once `image` has finished loading or failed, whichever comes first: at once where it has
  private def settled(image: Image, f: () => Unit): Unit =
    if (image.getProgress >= 1.0 || image.isError) f()
    else {
      var answered = false
      val answer: () => Unit = () => if (!answered && (image.getProgress >= 1.0 || image.isError)) {
        answered = true
        f()
      }
      image.progressProperty.addListener(new ChangeListener[Number] {
        override def changed(o: ObservableValue[? <: Number], was: Number, now: Number): Unit =
          if (now.doubleValue >= 1.0) {
            o.removeListener(this)
            answer()
          }
      })
      // (a download failing part-way through raises an error without the progress ever reaching the end)
      image.errorProperty.addListener(new ChangeListener[java.lang.Boolean] {
        override def changed(o: ObservableValue[? <: java.lang.Boolean], was: java.lang.Boolean,
                             now: java.lang.Boolean): Unit =
          if (now) {
            o.removeListener(this)
            answer()
          }
      })
    }

  // the SVG at `uri` drawn (`done` with null where it is none), read once however many ask: on a thread of its own
  // from the network, at once otherwise
  private def svgThen(uri: String, done: Image => Unit): Unit = svgs.get(uri) match {
    case Some(_) => done(sharper(uri, 0.0, 0.0).orNull)
    case None if notSvg.contains(uri) => done(null)
    case None if reading.contains(uri) => reading(uri) = done :: reading(uri)
    case None =>
      reading(uri) = List(done)
      val at = address(uri)
      val finish: Option[(String, Array[Byte])] => Unit = read => {
        val art = read.flatMap { case (kind, bytes) =>
          val svg = SvgImage.named(at, kind) || SvgImage.sniffed(DataAddress.text(bytes.take(SvgImage.sniffedBytes)))
          if (svg) SvgImage.art(DataAddress.text(bytes)) else None
        }
        art match {
          case Some(a) =>
            svgs(uri) = a
            SvgImage.drawn(uri, a)
          // (known to be none only once its bytes came: one that could not be had is read again as it is asked again)
          case None =>
            if (read.nonEmpty) {
              notSvg += uri
              SvgImage.undecoded(uri)
            }
        }
        val picture = art.flatMap(_ => sharper(uri, 0.0, 0.0)).orNull
        reading.remove(uri).getOrElse(Nil).reverse.foreach(_(picture))
      }
      if (at.startsWith("http")) {
        val thread = new Thread(() => {
          val read = fetch(at)
          javafx.application.Platform.runLater(() => finish(read))
        }, "everyui-svg")
        thread.setDaemon(true)
        thread.start()
      } else finish(fetch(at))
  }

  // the bytes at `at` and the type they came as ("" where they say none); None where they cannot be had
  private def fetch(at: String): Option[(String, Array[Byte])] =
    if (at.startsWith("data:")) DataAddress(at)
    else if (HeldBytes.is(at)) HeldBytes(at)
    else try {
      val connection = new java.net.URI(at).toURL.openConnection()
      connection.setConnectTimeout(10000)
      connection.setReadTimeout(20000)
      val in = connection.getInputStream
      try Some((Option(connection.getContentType).getOrElse(""), in.readAllBytes())) finally in.close()
    } catch {
      case _: java.io.IOException | _: IllegalArgumentException | _: java.net.URISyntaxException => None
    }

  /** A pointer's place in the scene in the app's units: over the size the app was drawn at as the event began
    * (everyui.theme.UiScale), so one that changes the size as it is heard (a click on a + that turns it up) is the
    * same place to every node it climbs through, and the one that consumed it is still known for it. */
  def unscaled(v: Double): Double = v / heardAt
  private var heardAt: Double = 1.0

  /** The root drawn `factor` times its size from its top left, and laid out in the scene over it, so its edges are the
    * window's whether larger or smaller: the scene sizes its root to itself, and is put right whenever it does. */
  def scaleRoot(factor: Double): Unit = if (root != null && scene != null) {
    val w = FxWindow.current
    val root = w.root
    val scene = w.scene
    val rootScale = w.scale
    def fitRoot(): Unit = fitted(root, scene, rootScale)
    if (!root.getTransforms.contains(rootScale)) {
      root.getTransforms.add(rootScale)
      // the size each input event begins at, before any node hears it
      scene.addEventFilter(javafx.scene.input.InputEvent.ANY, (_: javafx.scene.input.InputEvent) =>
        heardAt = everyui.theme.UiScale())
      root.widthProperty.addListener((_: javafx.beans.Observable) => fitRoot())
      root.heightProperty.addListener((_: javafx.beans.Observable) => fitRoot())
      scene.widthProperty.addListener((_: javafx.beans.Observable) => fitRoot())
      scene.heightProperty.addListener((_: javafx.beans.Observable) => fitRoot())
    }
    rootScale.setX(factor)
    rootScale.setY(factor)
    fitRoot()
  }
  private def fitted(root: Pane, scene: Scene, rootScale: javafx.scene.transform.Scale): Unit = {
    val w = scene.getWidth / rootScale.getX
    val h = scene.getHeight / rootScale.getY
    if (math.abs(root.getWidth - w) > 0.01 || math.abs(root.getHeight - h) > 0.01) root.resize(w, h)
  }

  lazy val settings: java.util.prefs.Preferences = java.util.prefs.Preferences.userRoot().node("everyui/" + app)

  /** The embed a key sent to `target` is meant for, "" for none: the name marked on it or the nearest node round it
    * (`embedKey`). */
  def embedOf(target: javafx.event.EventTarget): String = {
    var at: javafx.scene.Node = target match {
      case n: javafx.scene.Node => n
      case _ => null
    }
    var name = ""
    while (name.isEmpty && at != null) {
      val marked = at.getProperties.get(Host.embedKey)
      if (marked != null) name = marked.toString
      at = at.getParent
    }
    name
  }

  /** The node property that marks an embed (a web view, an editor): its value is the embed's name, and keys the window
    * sends to it or anything inside it are left to it (`Platform.keyEmbed`). */
  val embedKey: String = "everyui-embed"

  /** A JavaFX key by the web's name: the remote's keys by their names, anything typed by its text (a
    * letter held with Cmd and Option by its key). Alt+Left is ArrowLeft with Alt held: that it is Back is
    * `everyui.app.History`'s to say. */
  def keyName(e: KeyEvent): String = {
    val named = Map(KeyCode.ENTER -> "Enter", KeyCode.ESCAPE -> "Escape", KeyCode.UP -> "ArrowUp", KeyCode.DOWN -> "ArrowDown",
      KeyCode.LEFT -> "ArrowLeft", KeyCode.RIGHT -> "ArrowRight", KeyCode.TAB -> "Tab", KeyCode.BACK_SPACE -> "Backspace", KeyCode.SPACE -> " ",
      KeyCode.FAST_FWD -> "MediaFastForward", KeyCode.REWIND -> "MediaRewind", KeyCode.TRACK_NEXT -> "MediaTrackNext",
      KeyCode.TRACK_PREV -> "MediaTrackPrevious", KeyCode.PAGE_UP -> "PageUp", KeyCode.PAGE_DOWN -> "PageDown",
      KeyCode.HOME -> "Home", KeyCode.END -> "End", KeyCode.CONTEXT_MENU -> "ContextMenu", KeyCode.DELETE -> "Delete",
      // the modifiers on their own, as the web names them (a double-tap is one pressed twice)
      KeyCode.CONTROL -> "Control", KeyCode.SHIFT -> "Shift", KeyCode.ALT -> "Alt", KeyCode.META -> "Meta",
      KeyCode.COMMAND -> "Meta", KeyCode.WINDOWS -> "Meta")
    // a letter or a digit held with both Command and Option types nothing: named by its key, not the character Option
    // makes of it on a Mac, so a chord of Cmd+Alt and a letter matches there
    if (e.isMetaDown && e.isAltDown && (e.getCode.isLetterKey || e.getCode.isDigitKey)) e.getCode.getName.toLowerCase
    else named.getOrElse(e.getCode, if (e.getText.nonEmpty) e.getText else e.getCode.getName)
  }

  /** What Option makes of a letter or a digit on a Mac (`Platform.optionKey`): its key, which JavaFX names by the person's
    * layout, and the character it types, none for an accent waiting for the next key. */
  def optionOf(e: KeyEvent): everyui.event.OptionKey = {
    val code = e.getCode
    if (!e.isAltDown || e.isControlDown || e.isMetaDown || !(code.isLetterKey || code.isDigitKey) ||
      code.getName.length != 1 || !Platform.commandKey()) everyui.event.OptionKey.none
    else everyui.event.OptionKey(code.getName.toLowerCase,
      if (e.getText.isEmpty) everyui.event.OptionKey.Dead else e.getText)
  }

  /** With `--screenshot`, save the frozen frame as a PNG and exit. Written by hand (no AWT/ImageIO), so the
    * desktop stays buildable as a GraalVM native image without the java.desktop module. */
  def frozen(): Unit =
    if (screenshot.nonEmpty)
      javafx.application.Platform.runLater(() => {
        val image = scene.snapshot(null)
        val width = image.getWidth.toInt
        val height = image.getHeight.toInt
        val pixels = image.getPixelReader
        val rows = new java.io.ByteArrayOutputStream(width * height * 4 + height)
        var y = 0
        while (y < height) {
          rows.write(0) // filter: none
          var x = 0
          while (x < width) {
            val argb = pixels.getArgb(x, y)
            rows.write((argb >> 16) & 0xff); rows.write((argb >> 8) & 0xff); rows.write(argb & 0xff); rows.write((argb >>> 24) & 0xff)
            x += 1
          }
          y += 1
        }
        java.nio.file.Files.write(java.nio.file.Paths.get(screenshot), Png.encode(width, height, rows.toByteArray))
        javafx.application.Platform.exit()
      })
}

/** A minimal PNG encoder: 8-bit RGBA, one IDAT, zlib through java.util.zip. */
object Png {
  def encode(width: Int, height: Int, filteredRows: Array[Byte]): Array[Byte] = {
    val out = new java.io.ByteArrayOutputStream()
    out.write(Array[Byte](0x89.toByte, 'P', 'N', 'G', 13, 10, 26, 10))
    val header = java.nio.ByteBuffer.allocate(13)
    header.putInt(width).putInt(height).put(8.toByte).put(6.toByte).put(0.toByte).put(0.toByte).put(0.toByte)
    chunk(out, "IHDR", header.array())
    val deflater = new java.util.zip.Deflater(java.util.zip.Deflater.BEST_SPEED)
    deflater.setInput(filteredRows)
    deflater.finish()
    val compressed = new java.io.ByteArrayOutputStream(filteredRows.length / 4)
    val buffer = new Array[Byte](65536)
    while (!deflater.finished()) {
      val n = deflater.deflate(buffer)
      compressed.write(buffer, 0, n)
    }
    chunk(out, "IDAT", compressed.toByteArray)
    chunk(out, "IEND", Array.empty[Byte])
    out.toByteArray
  }

  private def chunk(out: java.io.ByteArrayOutputStream, kind: String, data: Array[Byte]): Unit = {
    val length = java.nio.ByteBuffer.allocate(4).putInt(data.length).array()
    out.write(length)
    val typeBytes = kind.getBytes(java.nio.charset.StandardCharsets.US_ASCII)
    out.write(typeBytes)
    out.write(data)
    val crc = new java.util.zip.CRC32()
    crc.update(typeBytes)
    crc.update(data)
    out.write(java.nio.ByteBuffer.allocate(4).putInt(crc.getValue.toInt).array())
  }
}

/** Backend node factories. */
object Nodes {
  /** A rich document's editing surface (everyui.rich.RichTextEditor): none here yet (`Platform.richEditing`). */
  def richEditor(): RenderNode = container()

  /** A form (`everyui.form.Form`): a container here. */
  def form(kind: String): RenderNode = container()

  /** A page of the web: nothing here, where the platform has no engine of its own to lend. */
  def web(bridge: String): RenderNode = container()

  /** An embed's box (everyui.component.Embed): a pane marked with `Host.embedKey`, so the keys are the guest's while
    * the focus is inside it, and, for a `site`, holding a web view that runs it (WebGuest) where one can be had. */
  def embed(name: String, site: everyui.component.EmbedSite): RenderNode = {
    val node = container()
    node.fx.getProperties.put(Host.embedKey, name)
    node.fx.asInstanceOf[Pane].setPickOnBounds(true)
    if (site != null) node.guest = WebGuest.make(node.fx.asInstanceOf[Pane], name, site)
    node
  }

  /** The scene's root pane. */
  def root(): RenderNode = new RenderNode(Host.root)

  /** A video: a container whose pane holds the player's view, clipped to it. */
  def video(): RenderNode = {
    val node = container()
    node.media = Some(new DesktopMedia(Some(node.fx.asInstanceOf[Pane])))
    node
  }

  /** Sound: a container with nothing to draw. */
  def audio(): RenderNode = {
    val node = container()
    node.media = Some(new DesktopMedia(None))
    node
  }

  /** A container — a `Pane` other nodes are appended to, sized 0x0 until given a size (a `div`'s default). */
  def container(): RenderNode = {
    val p = new RelatedPane()
    p.setMinSize(0.0, 0.0)
    p.setPrefSize(0.0, 0.0)
    p.setMaxSize(0.0, 0.0)
    p.setPickOnBounds(false)
    new RenderNode(p)
  }

  /** A drawing (everyui.draw.Drawing): a pane of shapes. */
  def drawing(): RenderNode = container()

  /** A paragraph of styled runs (`everyui.component.RichText`): a `RichFlow`, each run a `Text` of its own. */
  def richText(): RenderNode = {
    val node = new RenderNode(new RichFlow)
    Host.aligned.add(node)
    node
  }

  /** A text node — a `Text`, positioned by its baseline. */
  def text(): RenderNode = {
    val t = new RelatedText()
    t.setTextOrigin(VPos.BASELINE)
    t.setFontSmoothingType(FontSmoothingType.GRAY)
    t.setFill(Color.web("#1c1b1f"))
    t.setFont(FontWeights("System", 600, false, 32.0))
    val node = new RenderNode(t)
    Host.aligned.add(node)
    node
  }

  /** A Material Icons glyph, by codepoint, `size` pixels. */
  def icon(glyph: String, size: Double): RenderNode = {
    val node = text()
    node.setFont("Material Icons", 400, size)
    node.setText(glyph)
    node
  }

  /** A text field — a JavaFX `TextField`, or a `PasswordField` for a secret — with no box of its own. */
  def input(secure: Boolean): RenderNode = {
    val f = if (secure) new PastingPasswordField() else new PastingTextField()
    f.setStyle(RenderNode.fieldStyle("#1c1b1f"))
    f.setFocusTraversable(false)
    // words chosen in it take the selection made with the pointer, as a browser's do
    TextSelection.chosenIn(f)
    val node = new RenderNode(f)
    Host.aligned.add(node)
    node.applyAlign()
    node
  }

  /** A link: a container; its click follows it. */
  def link(): RenderNode = container()

  /** A drop-down draws itself here: its node is a line of text. */
  def select(): RenderNode = text()

  /** A box of lines to type in — a JavaFX `TextArea` — with no box of its own. */
  def textArea(): RenderNode = {
    val a = new PastingTextArea()
    a.setWrapText(true)
    TextSelection.chosenIn(a)
    a.setStyle(RenderNode.fieldStyle("#1c1b1f"))
    a.getStylesheets.add(RenderNode.areaSheet)
    // its scroll bar only once the words run well past the box, never a sliver of thumb for a line not yet grown into
    a.skinProperty.addListener((_, _, skin) => if (skin != null) javafx.application.Platform.runLater(() =>
      a.lookupAll(".scroll-bar").forEach {
        case bar: javafx.scene.control.ScrollBar if bar.getOrientation == javafx.geometry.Orientation.VERTICAL =>
          bar.opacityProperty.bind(
            javafx.beans.binding.Bindings.when(bar.visibleAmountProperty.lessThan(0.85)).`then`(1.0).otherwise(0.0))
        case _ => ()
      }))
    a.setFocusTraversable(false)
    val node = new RenderNode(a)
    Host.aligned.add(node)
    node.applyAlign()
    node
  }

  /** An image node — an `ImageView` stretched to its box. */
  def image(uri: String, width: Double, height: Double): RenderNode = {
    val i = new RelatedImage()
    i.setPreserveRatio(false)
    i.setSmooth(true)
    val node = new RenderNode(i)
    node.setWidth(width)
    node.setHeight(height)
    node.setImageSource(uri)
    node
  }
}

/** The handful of non-render platform services the slice needs. */
object Platform {
  /** The sizes of `nodes` (`MeasuredFeature`'s batch), each read in turn. */
  def sizesOf(nodes: List[RenderNode]): List[(Double, Double)] = nodes.map(_.getSize())

  /** Whether this device can go on playing in a corner of whatever the viewer does next, and doing it. */
  /** Whether this platform has a browser engine to lend a page (Nodes.web): not yet here. */
  def webViews(): Boolean = false
  /** No engine to warm (WebView.prewarm). */
  def prewarmWeb(): Unit = ()
  /** Whether a sound or a video of `contentType` plays `in` a WebView's page (never: no engine shows a page here) or a
    * player: JavaFX Media's own list, MP4 and M4A (H.264, AAC), MP3, WAV, AIFF and HLS; not WebM, Ogg or FLAC. */
  def canPlay(contentType: String, in: everyui.media.PlayIn): Boolean =
    in == everyui.media.PlayIn.VideoView && everyui.media.MediaTypes.listed(contentType, List("video/mp4", "video/x-m4v",
      "audio/mp4", "audio/x-m4a", "audio/aac", "audio/mpeg", "audio/mp3", "audio/wav", "audio/x-wav", "audio/wave",
      "audio/aiff", "audio/x-aiff", "application/vnd.apple.mpegurl", "application/x-mpegurl"))
  /** Whether a web guest runs in an embed here: where the app was built with JavaFX's web view (WebGuest). */
  def embeds(): Boolean = WebGuest.available
  /** Why what is behind a WebView does not show through it where its page is clear (`WebView.seenThrough`): no engine
    * shows a WebView's page here. */
  def webNotSeenThrough(): Option[String] = Some("no engine shows a WebView's page on the JavaFX desktop")
  /** Whether a WebView says where its page has gone and asks of where it goes (`WebView.followsAddress`,
    * `stopsNavigations`), and why it has no profile of its own (`whyNotFresh`): no engine shows a page here. */
  def webFollowsAddress(): Boolean = false
  def webStopsNavigations(): Boolean = false
  def webNotFresh(): Option[String] = Some("no engine shows a WebView's page on the JavaFX desktop")
  /** The same of an embed's guest (`Embed.seenThrough`): None where the app was built with JavaFX's web view, whose page
    * fill is clear. */
  def embedNotSeenThrough(): Option[String] =
    if (WebGuest.available) None else Some("built without JavaFX's web view: no guest runs in an embed")

  def corners(): Boolean = false

  def toCorner(): Boolean = false

  /** What to do when the app is at the front again after being away: its window restored after it was minimised
    * (Desktop.launch), told once and never at launch. Another window in front of it is not away. */
  def onResume(f: () => Unit): () => Unit = facts.onResume(f)

  def resumed(): Unit = facts.resumed()

  // what the desktop keeps of the window acting (its paths, its values, who hears it): each window its own
  private def facts: everyui.window.WindowFacts = FxWindow.current.facts

  /** What to do when the app is no longer shown: here its window minimised (JavaFX says nothing of workspaces), never
    * as it closes (`onClose`). A player wants to know, because nobody is watching it now. Returns what stops it being
    * told. */
  def onAway(f: () => Unit): () => Unit = facts.onAway(f)

  /** `f` told as the platform says memory is short, on the FX thread, after EveryUI's own caches are let go
    * (`everyui.perf.MemoryPressures`): here the JVM's tenured heap past 85% of its most after a collection, critical
    * past 95% (`HeapWatch`). Returns what stops it being told. */
  def onMemoryPressure(f: everyui.MemoryPressure => Unit): () => Unit = {
    Host.watchMemory()
    everyui.perf.MemoryPressures.listen(f)
  }

  /** Said by the platform when it happens. */
  def away(): Unit = facts.away()

  /** The app asks before it is left while `guard` answers true, or any other guard does: here its window's close asks
    * Stay or Leave (WindowLeave). What removes it. */
  def leaveGuard(guard: () => Boolean): () => Unit = everyui.app.LeaveGuards.add(guard)
  /** Guarded while `flag` is set. */
  def leaveGuardWhile(flag: reactify.Val[Boolean]): () => Unit = everyui.app.LeaveGuards.addWhile(flag)
  /** Leave the app as Back from its first screen does: nothing, and false, as Back leaves no window here. A window closes
    * with `everyui.Window.close`, and the app ends with `quit`. (0.1.119) */
  def leaveApp(): Boolean = false

  // (an address's secrets masked, a stream's token with them, whatever is logged: everyui.log.Redact)
  def log(message: String): Unit = println(everyui.log.Redact("[ui] " + message))

  /** A failure with its cause: the console gets the stack, an address's secrets in it masked as well. */
  def logError(message: String, t: Throwable): Unit = {
    println(everyui.log.Redact("[ui] ERROR " + message + ": " + t.toString))
    val stack = new java.io.StringWriter
    t.printStackTrace(new java.io.PrintWriter(stack))
    System.err.print(everyui.log.Redact(stack.toString))
  }

  def ticks(): Double = System.nanoTime() / 1.0e6

  def imagePath(name: String): String = resolvePath("/images/" + name)

  /** The window's content size. */
  def kind: PlatformKind = PlatformKind.Desktop
  /** A window has a pointer and a keyboard; `--pointer=false` on the launch tries a phone's touch, and `--remote=true` or
    * `--keyboard=false` a TV's behaviour. */
  def pointerSupport(): Boolean = !Host.args.get("pointer").contains("false")
  def touchSupport(): Boolean = Host.args.get("pointer").contains("false")
  def remoteNavigation(): Boolean = Host.args.get("remote").contains("true")
  def keyboardSupport(): Boolean = !remoteNavigation() && !Host.args.get("keyboard").contains("false")

  /** The shared ScrollContainer scrolls. */
  def nativeScroll(): Boolean = false
  /** The system's browser (or the app that owns the address) at `url`, and `done` told whether it was opened: what
    * nothing opens (no browser, an address it cannot read) is logged, as on Android. */
  def openUrl(url: String, done: Boolean => Unit = _ => ()): Unit = {
    val opened = try {
      java.awt.Desktop.getDesktop.browse(new java.net.URI(url))
      true
    }
    catch { case t: Throwable => log("openUrl: nothing opens " + url + " (" + t.toString + ")"); false }
    done(opened)
  }
  /** A window has no page to leave: the browser opens `url`. */
  def navigate(url: String): Unit = openUrl(url)
  /** The window's title. */
  /** A page's description of itself (`everyui.seo.SEO`): only its title has a place here. */
  def setSEO(meta: everyui.seo.SEO): Unit = setTitle(meta.title)
  /** The first screen is drawn: nothing was standing in for it. */
  def drawn(): Unit = ()
  /** Whether a component's size is read in a batch before the frame is drawn (`MeasuredFeature`) rather than at once:
    * here it is read at once. */
  def measuresInBatches: Boolean = false
  /** Whether a line of words held to a limit is cut there with an ellipsis, and wrapping words wrapped there, by the
    * platform itself, with nothing measured (`TextView`): not here, where the words are measured and cut. */
  def cutsAtLimit: Boolean = false
  def beforePaint(f: () => Unit): Unit = f()
  /** `f` once the page has been painted at least once: here, at once, there being no page painted before the app. */
  def afterFirstPaint(f: () => Unit): Unit = f()

  def setTitle(title: String): Unit = if (Hop.offThread) Hop(() => setTitle(title)) else Option(Host.scene).flatMap(s => Option(s.getWindow)).foreach {
    case stage: javafx.stage.Stage => stage.setTitle(title)
    case _ => ()
  }
  /** Words for a screen reader to read out (a new message in a chat): no reader of roles or descriptions reaches this
    * platform's nodes (`setSemantics`), so nothing is said. */
  /** Whether a `Backdrop` plays a video behind a screen (`videoSource`): not here, where it keeps its picture. */
  def backdropVideo(): Boolean = false

  /** A light tick under the finger (`everyui.event.Haptics`): nothing here has one to give. */
  def hapticTick(): Unit = ()

  /** Whether people ask for less motion (`everyui.motion.ReduceMotion`): no setting is read here, so never. */
  def reduceMotion(): Boolean = false
  /** The setting as it changes: it never does here. */
  def watchReduceMotion(f: Boolean => Unit): Unit = ()
  /** "dark" or "light": the system's scheme as JavaFX reads it (a desktop's own setting, where it has one). */
  /** No text size of the system's is read here: 1. */
  def systemTextScale(): Double = 1.0
  def watchTextScale(f: Double => Unit): Unit = ()
  /** No setting for more time to read or act is read here: 1. */
  def timeScale(): Double = 1.0
  def systemColorScheme(): String =
    try if (javafx.application.Platform.getPreferences.getColorScheme == javafx.application.ColorScheme.DARK) "dark"
      else "light"
    catch { case _: Throwable => "dark" }
  /** The scheme as the person changes it. */
  def watchColorScheme(f: String => Unit): Unit =
    try javafx.application.Platform.getPreferences.colorSchemeProperty.addListener((_, _, s) =>
      f(if (s == javafx.application.ColorScheme.DARK) "dark" else "light"))
    catch { case _: Throwable => () }
  def announce(words: String): Unit = ()
  def alert(words: String): Unit = ()
  /** A desktop keeps its own screen timing. */
  def keepAwake(on: Boolean): Unit = ()
  /** A count of what is new on the app's icon: on a Mac its Dock icon's badge (`java.awt.Taskbar`), "9+" over 9;
    * elsewhere none, a window's taskbar having no simple one. */
  def setBadge(count: Int): Unit = DockBadge.set(count)
  /** Whether the person lets the app show notifications (`showNotice`): on Linux, Granted while the desktop's
    * notification server (or the portal's, inside Flatpak) answers on the session bus, Refused while none does
    * (`everyui.tray.DesktopNotices`); on macOS and Windows, which show none here, Refused. */
  def notificationPermission: reactify.Val[everyui.Permission] = notices.permission
  /** Asking for notifications: Linux has no prompt, so its server is looked for again; nothing elsewhere. */
  def askNotificationPermission(): Unit = notices.ask()
  /** A notification, on Linux, through the desktop's notification server: its tag replacing the one before, a click
    * bringing the window that asked to the front. None on macOS and Windows. */
  def showNotice(notice: everyui.push.Notice, onClick: () => Unit): Unit = notices.show(notice, onClick)
  private[everyui] lazy val notices: everyui.tray.DesktopNotices = new everyui.tray.DesktopNotices(() => Host.app,
    () => everyui.tray.DesktopNotices.busPath.nonEmpty || {
      val os = System.getProperty("os.name", "").toLowerCase
      !(os.startsWith("mac") || os.contains("darwin") || os.startsWith("windows"))
    }, _ => ())
  /** Every colour on the screen scaled, channel by channel (1 each leaves it as it is): the root multiplied by a flat
    * colour of the three, or left alone. */
  def tint(red: Double, green: Double, blue: Double): Boolean = {
    if (Host.root != null) Host.root.setEffect(
      if (red >= 0.999 && green >= 0.999 && blue >= 0.999) null
      else new javafx.scene.effect.Blend(javafx.scene.effect.BlendMode.MULTIPLY, null,
        new javafx.scene.effect.ColorInput(0.0, 0.0, 16384.0, 16384.0, javafx.scene.paint.Color.color(
          math.max(0.0, math.min(1.0, red)), math.max(0.0, math.min(1.0, green)), math.max(0.0, math.min(1.0, blue))))))
    true
  }
  /** The app named (`NaboTV (tv.nabo.app)`) to the servers its pictures come from, as their User-Agent: a map's tile
    * server refuses a bare `Java/21`. Before the first picture loads (the JDK reads it once). */
  def identify(app: String): Unit = System.setProperty("http.agent", app)

  /** Whether copyText reaches a clipboard: it does, unless `--clipboard=false` on the launch tries a platform without one
    * (a Roku, an Apple TV). */
  def clipboard(): Boolean = !Host.args.get("clipboard").contains("false")
  /** Whether people select text with the pointer (`Component.selectable`, `TextSelection`): as on the web, but for a
    * television's behaviour (`--remote=true`). */
  def selectsText(): Boolean = !remoteNavigation()
  /** The words selected with the pointer, or "". */
  def selectedText(): String = if (selectsText()) TextSelection.text() else ""
  /** The words selected as clean HTML and plain prose, where they lie in views that say how they copy
    * (`Component.copyAs`, `TextSelection`). */
  def selectedRich(): Option[(String, String)] = if (selectsText()) TextSelection.selection() else None
  def copyText(text: String): Unit = if (Hop.offThread) Hop(() => copyText(text)) else {
    val content = new ClipboardContent()
    content.putString(text)
    Clipboard.getSystemClipboard.setContent(content)
  }
  /** `text` on the clipboard, then `done` told whether it was put there: never with `--clipboard=false`. */
  def copyThen(text: String, done: Boolean => Unit): Unit =
    if (Hop.offThread) Hop(() => copyThen(text, done))
    else if (!clipboard()) done(false)
    else {
      val content = new ClipboardContent()
      content.putString(text)
      done(try Clipboard.getSystemClipboard.setContent(content) catch { case _: Exception => false })
    }
  /** `html` and `text` on the clipboard together: an email or a document pastes the HTML, a plain field the text. */
  def copyRich(html: String, text: String): Unit = if (Hop.offThread) Hop(() => copyRich(html, text)) else {
    val content = new ClipboardContent()
    content.putHtml(html)
    content.putString(text)
    Clipboard.getSystemClipboard.setContent(content)
  }

  /** No address bar, but a path all the same: `--path=` to start at a screen, and whatever the app pushes after, kept
    * as a browser keeps its history (`everyui.app.PathHistory`). */
  def path(): String = Host.path
  def pushPath(path: String): Unit = {
    Host.paths.push(path)
    Host.path = path
  }
  /** The path after a step back or forward through the history (`historyBack`, or a Back nothing in the app took). */
  def onPath(f: String => Unit): Unit = Host.paths.listen(f)

  /** An ARB file's messages (everyui.i18n.Arb). */
  def parseMessages(arb: String): Map[String, String] = everyui.i18n.Arb.parse(arb)

  /** A text file under the assets (a translation), by the URI `resolvePath` makes, at once; or one at an http(s) URL
    * (an SVG icon), read off the thread that draws and answered on it; "" if it is not there. */
  def readText(path: String, done: String => Unit): Unit =
    if (path.startsWith("http://") || path.startsWith("https://")) offThread(() => {
      val text =
        try {
          val connection = new java.net.URI(path).toURL.openConnection()
          connection.setConnectTimeout(10000)
          connection.setReadTimeout(30000)
          val in = connection.getInputStream
          try new String(in.readAllBytes(), java.nio.charset.StandardCharsets.UTF_8) finally in.close()
        } catch { case _: Exception => "" }
      later(() => done(text))
    })
    else done(
      try java.nio.file.Files.readString(java.nio.file.Paths.get(new java.net.URI(path)))
      catch { case _: Exception => "" })

  /** The character at a Unicode code point, as a string. */
  def fromCodePoint(codePoint: Int): String = new String(Character.toChars(codePoint))

  /** The system's language, as a BCP 47 tag (`en-US`); `--language=` on the launch tries another. */
  def language(): String = Host.args.getOrElse("language", java.util.Locale.getDefault.toLanguageTag)

  /** The app's language: the platform chooses its own faces for the script, so there is nothing to do. */
  def setLanguage(code: String): Unit = ()

  /** The window's reading direction: every text node and field re-aligns. */
  def setDirection(rtl: Boolean): Unit = if (Hop.offThread) Hop(() => setDirection(rtl)) else {
    Host.rtl = rtl
    // (walked over a copy, so a node made meanwhile on a worker waits only for the copy)
    val nodes = Host.aligned.synchronized(new java.util.ArrayList[RenderNode](Host.aligned))
    nodes.forEach(_.applyAlign())
  }

  /** Run `f` on the JavaFX thread, soon: how a reply from another thread reaches the components. */
  /** Back a path, which the app hears (`onPath`): whether there was one. The screen manager keeps its own history
    * here, and never asks. */
  def historyBack(): Boolean = arrive(Host.paths.back())

  /** No address bar: the path is the app's alone, set in place of the one it had. */
  def replacePath(path: String): Unit = {
    Host.paths.replace(path)
    Host.path = path
  }

  /** The history of the window acting started afresh at the path showing, as at a launch there: nothing to go back or
    * forward to. The app is told nothing, its path being the same. (0.1.119) */
  def clearPaths(): Unit = Host.paths.clear()

  /** Forward a path, as `historyBack`. */
  def historyForward(): Boolean = arrive(Host.paths.forward())

  /** Whether there is a path to go back to, or forward to again (`everyui.app.PathHistory`): for an app's own Back and
    * Forward buttons. */
  def canGoBack: reactify.Val[Boolean] = Host.paths.canBack
  def canGoForward: reactify.Val[Boolean] = Host.paths.canForward
  /** A step back or forward through the paths, as the keys made for it take one (`everyui.app.History`): whether
    * there was one. */
  def back(): Boolean = historyBack()
  def forward(): Boolean = historyForward()

  private def arrive(step: Option[String]): Boolean = facts.arrive(step)

  /** A BrowserBack or BrowserForward nothing in the app took, a path back or forward where the app listens to its path
    * (`everyui.app.History.untaken`): whether it went. */
  private[everyui] def untaken(key: String): Boolean = key match {
    case everyui.app.History.BackKey | everyui.app.History.ForwardKey => everyui.app.History.untaken(key, Host.paths)
    // Ctrl+C that nothing took: the words selected with the pointer copied, as a browser copies a page's
    case _ => TextSelection.copyKey(key)
  }

  /** A value kept for the window acting alone, as long as it is open, as a browser window's session storage. "" when
    * there is none. */
  def windowSetting(name: String): String = facts.settings.getOrElse(name, "")

  /** Keep `value` under `name` for the window acting; "" forgets it. */
  def saveWindowSetting(name: String, value: String): Unit =
    facts.settings = if (value.isEmpty) facts.settings - name else facts.settings + (name -> value)

  /** The time zone the device is in, as IANA names it ("America/Chicago"). */
  def timeZone(): String = java.util.TimeZone.getDefault.getID

  /** `f` told as the time zone changes (everyui.date.TimeZones). What stops it being told. */
  def onTimeZone(f: () => Unit): () => Unit = everyui.date.TimeZones.onChange(f)

  /** An address the app will have only later opened once it does: nothing here refuses an open that comes late. */
  def openUrlLater(waiting: String = ""): everyui.app.UrlTarget =
    new everyui.app.UrlTarget(url => openUrl(url), () => ())

  /** A moment marked (everyui.perf.Marks), logged where the app was launched with `marks=1`, for a check to read. */
  def marked(name: String, at: Double): Unit = if (launchArg("marks") == "1") log("[mark] " + name + " " + at.toString)
  /** A check a harness reads (`everyui.access.Access.expose`): a web page's alone, so nothing here. */
  def expose(name: String, f: () => String, json: Boolean): Unit = ()

  /** What to do as the app's window gets the focus back from another window in front of it. What stops it being
    * told. */
  def onFocus(f: () => Unit): () => Unit = facts.onFocus(f)

  /** What to do as the app's window loses the focus to another, though it may still be in sight. */
  def onBlur(f: () => Unit): () => Unit = facts.onBlur(f)

  /** Whether the app's window has the focus now: the stage's own say, or as it last said where there is none. */
  def windowFocused(): Boolean = Option(Host.scene).flatMap(s => Option(s.getWindow)).fold(facts.focused)(_.isFocused)

  /** Said by the platform as the window gets the focus (`has`) or loses it; told once each way. */
  def windowFocus(has: Boolean): Unit = facts.focusNow(has)

  /** What to do as the window acting is closed for good (the app with it, where it is the last). Only what can be done
    * at once, then and there. What stops it being told. */
  def onClose(f: () => Unit): () => Unit = facts.onClose(f)

  /** Said by the platform as the window acting is closed. */
  def closing(): Unit = facts.closing()

  /** A new window of this app at `path` (in the app: `/w/3`, never another site), in this process, its content made by
    * the launch's `run` with it acting (`everyui.Window`, `Desktop`): the size of this one and 32 pixels below and to the
    * right of it. False where the path is not the app's. */
  def openWindow(path: String, geometry: Option[everyui.WindowGeometry] = None, name: String = ""): Boolean =
    everyui.window.Windows.valid(path) && everyui.window.Windows.openAt(path, geometry, name)

  /** Whether a rich document is edited in place here (everyui.rich.RichTextEditor): not yet, its Markdown instead. */
  def richEditing(): Boolean = false

  /** The screen's safe area: none here (a browser keeps a page inside its own; a window, a television, have none). */
  def safeArea(): everyui.layout.Insets = everyui.layout.Insets.none
  /** The whole window, where it reaches past the screen the app is laid out in, behind a phone's bars: nowhere here. */
  def windowBox(): Option[everyui.spatial.Rect] = None

  /** What the window shows outside the screen the app is laid out in (a phone's bars, round a cutout), as a dialog's
    * sheet covers the screen: `hex`, or the theme's background for "". Nothing lies outside it here. */
  def setEdges(hex: String): Unit = ()
  /** Whether a page declares the theme's colour scheme: there is no page here, so nothing is declared. */
  def declareColorScheme(on: Boolean): Unit = ()

  /** Which build is running, as the launch says it (`--build=…`); "" where it does not. */
  def buildId(): String = launchArg("build")

  /** The app cannot start itself again into a new build here. */
  def reload(): Boolean = false

  // a desktop is taken to have a network: nothing here follows it
  private val onlineNow = reactify.Var[Boolean](true)

  /** Whether the device has a network: always here, where nothing follows it; a socket finds out by trying. */
  def online: reactify.Val[Boolean] = onlineNow

  /** The network said to have gone (`false`) or come back (`true`), as a platform that follows it says it: for a spec
    * of what follows `online`. */
  private[everyui] def networkIs(on: Boolean): Unit = onlineNow @= on

  /** `f` on a thread that does not draw, for work a frame should not wait on (a large document parsed or written);
    * whatever it hands back goes by `later`. A failure is logged, told (`Errors.onCallbackThrow`, as "Platform.offThread")
    * and goes no further. */
  def offThread(f: () => Unit): Unit = RenderNode.work.execute(() =>
    try f() catch { case t: Throwable => everyui.error.Errors.callbackThrew("Platform.offThread", t) })

  /** Whether this is the thread that draws, the FX thread: where a change to what is drawn is made at once (`Hop`). */
  def onDrawingThread(): Boolean = javafx.application.Platform.isFxApplicationThread
  /** Whether `node` is read on the FX thread rather than here: here is another thread and the node is in a window,
    * where its changes are on their way to the FX thread (`Hop`), so what it measures here is what it was. */
  def readsLater(node: RenderNode): Boolean = Hop.needed(node)

  def later(f: () => Unit): Unit = {
    if (everyui.debug.Debug.events) everyui.debug.DebugEvents.later()
    val told = inWindow(f)
    javafx.application.Platform.runLater(() => guarded("Platform.later", told))
  }
  // asked on the FX thread, told in the window acting then (`everyui.Window.current`), whatever acts as it comes
  private def inWindow(f: () => Unit): () => Unit = {
    val in = if (javafx.application.Platform.isFxApplicationThread) everyui.Window.asked else null
    if (in == null) f else () => if (in.isOpen) in.within(f()) else f()
  }
  /** `f` once what is running now is done: `later` here. */
  def afterTurn(f: () => Unit): Unit = later(f)
  /** `f` on the FX thread once `seconds` have passed, on a later turn of it (Timers). */
  def after(seconds: Double, f: () => Unit): Unit = {
    if (everyui.debug.Debug.events) everyui.debug.DebugEvents.after(seconds)
    val told = inWindow(f)
    Timers.after(seconds, () => guarded("Platform.after", told))
  }
  // A callback run on the FX thread for the app (`later`, `after`): a throw out of it, which went to the thread's
  // handler and the console, caught, counted (`errorsSeen`) and told (`Errors.onCallbackThrow`), as on Android; only
  // the VM's own breakdowns go on.
  private def guarded(where: String, f: () => Unit): Unit =
    try f() catch {
      case t: Throwable =>
        if (t.isInstanceOf[InternalError] || t.isInstanceOf[UnknownError]) throw t
        uncaught.incrementAndGet()
        everyui.error.Errors.callbackThrew(where, t)
    }

  /** A value kept across launches (the user's preferences store), or "" when there is none. */
  def setting(name: String): String = Host.settings.get(name, "")
  /** Keep `value` under `name`; "" forgets it. */
  // nowhere safer than the settings to keep a secret here
  def secret(name: String): String = setting(name)
  def saveSecret(name: String, value: String): Unit = saveSetting(name, value)
  /** The secret kept under `name`, told to `got` at once: reading one here holds nothing up. */
  def secretThen(name: String, got: String => Unit): Unit = got(secret(name))

  def saveSetting(name: String, value: String): Unit = {
    if (value.isEmpty) Host.settings.remove(name) else Host.settings.put(name, value)
    Host.settings.flush()
  }
  /** Keep `value` under `name` on disk before this returns ("" forgets it): the preferences flushed to their store,
    * as `saveSetting` already does here. Whether it was written. */
  def saveSettingNow(name: String, value: String): Boolean =
    try {
      if (value.isEmpty) Host.settings.remove(name) else Host.settings.put(name, value)
      Host.settings.flush()
      true
    } catch { case t: Throwable => logError("The setting " + name + " was not written", t); false }

  /** The device's own store of documents (see [[everyui.store.Store]]). Files beside the app's own directory in
    * the home folder, rather than the preferences, which are meant for small values and have a limit on each. */
  private def storeSafe(name: String): String =
    name.map(c => if (c.isLetterOrDigit || c == '.' || c == '-') c else '_')
  private def storeDir(space: String): java.io.File = {
    val home = new java.io.File(System.getProperty("user.home"), "." + Host.app.toLowerCase)
    val dir = new java.io.File(new java.io.File(home, "store"), storeSafe(space))
    dir.mkdirs()
    dir
  }
  private def storeFile(space: String, key: String): java.io.File =
    new java.io.File(storeDir(space), storeSafe(key) + ".json")

  def storeGet(space: String, key: String, got: Option[String] => Unit): Unit = got(
    try {
      val file = storeFile(space, key)
      if (!file.isFile) None
      else {
        val text = new String(java.nio.file.Files.readAllBytes(file.toPath), "UTF-8")
        if (text.isEmpty) None else Some(text)
      }
    } catch { case _: Throwable => None })

  def storePut(space: String, key: String, value: String, done: () => Unit): Unit = {
    try java.nio.file.Files.write(storeFile(space, key).toPath, value.getBytes("UTF-8"))
    catch { case _: Throwable => () }
    done()
  }

  def storeDelete(space: String, key: String, done: () => Unit): Unit = {
    try storeFile(space, key).delete() catch { case _: Throwable => () }
    done()
  }

  def storeKeys(space: String, got: List[String] => Unit): Unit = got(
    Option(storeDir(space).listFiles()).getOrElse(Array.empty[java.io.File]).toList
      .map(_.getName).filter(_.endsWith(".json")).map(n => n.substring(0, n.length - 5)))

  def storeClear(space: String, done: () => Unit): Unit = {
    Option(storeDir(space).listFiles()).getOrElse(Array.empty[java.io.File])
      .foreach(f => try f.delete() catch { case _: Throwable => () })
    done()
  }

  /** What this machine calls itself. */
  /** What it is, as its maker names it; the same as its name where the platform knows no more than that. */
  def deviceModel(): String = deviceName()

  def launchesApps(): Boolean = false
  /** The hardware facts a performance report is read with: none this platform will say. */
  def deviceProfile(): List[(String, String)] = Nil

  /** What the machine says of itself (`everyui.perf.Perf.device`): its system, the heap the app may have and its cores. */
  def deviceHint(): everyui.perf.DeviceHint =
    everyui.perf.DeviceHint(
      model = Some(System.getProperty("os.name") + " " + System.getProperty("os.arch")),
      appMemoryMb = Some((Runtime.getRuntime.maxMemory / (1024L * 1024L)).toInt),
      cores = Some(Runtime.getRuntime.availableProcessors))
  /** A desktop says nothing of its memory running low. */
  def memoryLevel(): String = ""
  /** The share of the heap the app may have that is in use. */
  def memoryUsedPct(): Int = {
    val r = Runtime.getRuntime
    ((r.totalMemory - r.freeMemory).toDouble * 100.0 / r.maxMemory.toDouble).toInt
  }
  /** Its memory in words, for `everyui.perf.FrameLog`: the heap in use and what it may grow to. */
  def memoryNote(): String = {
    val r = Runtime.getRuntime
    val used = (r.totalMemory - r.freeMemory).toDouble
    "heap " + everyui.perf.FrameLog.megabytes(used) + " of " + math.round(r.maxMemory.toDouble / 1048576.0).toString +
      " MB (" + math.round(used * 100.0 / r.maxMemory.toDouble).toString + "%)"
  }

  /** How often the display is drawn, in Hz, for where a frame counts as dropped (`everyui.perf.QualityPolicy`): not
    * said here, 0. */
  def refreshRate(): Double = 0.0
  /** How many errors nothing caught this run has seen (a thread's uncaught exception), counted from the first time it
    * is asked: what was uncaught before still goes where it went (the handler there was, else the console). */
  def errorsSeen(): Int = {
    hearUncaught
    uncaught.get
  }
  /** Turns cut off by the platform (a Roku's): none here. */
  def turnsCutOff(): Int = 0
  /** `f` told the message and the stack of every exception a thread throws and nothing catches, before it goes where
    * it went (the handler there was: Android's crash, else the console). */
  def onUncaught(f: (String, String) => Unit): Unit = {
    hearUncaught
    uncaughtHooks = uncaughtHooks :+ f
  }
  /** The launch beacon and the other certification beacons a Roku channel sends (`beacon`): none here. */
  def launchComplete(): Unit = ()
  def beacon(name: String): Unit = ()
  /** Whether the viewer is signed in: told to a Roku (its Roku Event Dispatcher, certification's 4.3); nothing here. */
  def signedIn(on: Boolean): Unit = ()
  /** `t`'s stack as the JVM prints it, with what caused it. */
  def stackOf(t: Throwable): String = {
    val out = new java.io.StringWriter
    t.printStackTrace(new java.io.PrintWriter(out))
    out.toString
  }
  @volatile private var uncaughtHooks: List[(String, String) => Unit] = Nil
  private val uncaught = new java.util.concurrent.atomic.AtomicInteger(0)
  private lazy val hearUncaught: Unit = {
    val before = Thread.getDefaultUncaughtExceptionHandler
    Thread.setDefaultUncaughtExceptionHandler((thread: Thread, t: Throwable) => {
      uncaught.incrementAndGet()
      uncaughtHooks.foreach(f => try f(t.toString, stackOf(t)) catch { case _: Throwable => () })
      if (before != null) before.uncaughtException(thread, t)
      else {
        System.err.print("Exception in thread \"" + thread.getName + "\" ")
        t.printStackTrace(System.err)
      }
    })
  }

  /** Whether this platform can take a picture of the app's own window (`everyui.capture.Snapshot`): JavaFX draws it. */
  def screenshots: Boolean = SnapshotAccess.supported()

  /** What the app is showing, as a PNG in base64, no more than 1920 across; "" where it cannot be had, and off the FX
    * thread. Its own window as JavaFX draws it, never the screen. Taken and written at once, so a frame waits for it:
    * `Snapshot.window()` writes it off the thread that draws. */
  def screenshot(): String = SnapshotAccess.screenshot()

  // nothing here says which codecs it has, so none is ruled out: a wrong no costs a transcode nobody needed
  def decodes(codec: String): Boolean = true
  /** The same, whatever the container, profile, level and bit depth: nothing here says. */
  def decodes(codec: String, container: String, profile: String = "", level: String = "", bitDepth: Int = 0): Boolean =
    decodes(codec)
  // an app here is updated by whatever put it here, never by itself
  def canInstallApps(): Boolean = false
  def openInstallSettings(): Unit = ()
  def installApp(url: String, progress: Double => Unit, done: Option[String] => Unit): Unit =
    done(Some("Updates install only on Android"))
  // only a browser says which of a site's own apps are installed
  def relatedApps(): everyui.async.Task[Option[List[everyui.RelatedApp]]] = everyui.async.Task.pure(None)
  /** Something large was let go: nothing to do where the runtime collects on its own. */
  def collect(): Unit = ()
  /** Whether `blur` is drawn: it is, but below Full (`everyui.perf.Quality`). */
  def blurs(): Boolean = everyui.perf.Quality.effects
  /** Whether text can hold emoji: the system's fonts draw them. */
  def emoji(): Boolean = true
  // nothing here turns speech into words
  def dictation(): Boolean = false
  def dictate(heard: (String, Boolean) => Unit, ended: () => Unit): () => Unit = {
    ended()
    () => ()
  }
  def localAddress(): String = ""
  def deviceSerial(): String = ""

  /** Whether this is a build made to be tried, not one people are given (CONSUMING, "A build made to be tried"): one
    * run with `-Deveryui.debugBuild=true`, as nothing else tells it here. */
  def debugBuild: Boolean = System.getProperty("everyui.debugBuild") == "true"

  /** Where the app came from, and which build it is: nothing this platform can say. */
  def installStore(): String = ""
  def appVersion(): Int = 0
  def appVersionName(): String = ""

  /** The device's own caption settings, where it has any: not here. */
  def captionStyle(): Option[everyui.text.CaptionStyle] = None

  /** The system's version, as the JVM has it ("6.17.2", "15.4", "10.0"). */
  def osVersion(): String = System.getProperty("os.version", "")

  def deviceName(): String =
    try java.net.InetAddress.getLocalHost.getHostName
    catch { case _: Exception => "Desktop" }

  /** A desktop has text fields of its own. */
  def nativeInput(): Boolean = true
  /** Only a platform without text fields asks its keyboard for a value. */
  def editText(title: String, value: String, secure: Boolean, done: String => Unit): Unit = ()
  /** `editText` for a field asking for `autofill` (`Autofill.token`), and holding digits where `numeric` (a PIN, a
    * code), which say nothing more here. */
  def editField(title: String, value: String, secure: Boolean, autofill: String, numeric: Boolean,
                done: String => Unit): Unit = editText(title, value, secure, done)

  /** A registered face loads from its file when first used. */
  def registerFont(face: Face): Unit = ()
  /** A colour emoji face for where the system has none (`Faces.colorEmoji`): the system draws its own here, so none
    * is taken. */
  def registerColorEmoji(face: Face): Boolean = false

  /** The window in the app's units: its size over the size the app is drawn at (everyui.theme.UiScale). */
  def screenWidth(): Double = Host.scene.getWidth / everyui.theme.UiScale()
  def screenHeight(): Double = Host.scene.getHeight / everyui.theme.UiScale()
  /** The window across before the size the app is drawn at, which the device's text size is held to. */
  def screenRoom(): Double = Host.scene.getWidth
  /** Screen pixels to a layout unit: the output scale of the screen the window is on (2 on a HiDPI display), times the
    * size the app is drawn at. */
  def pixelRatio(): Double =
    Option(Host.scene.getWindow).map(_.getOutputScaleX).filter(_ > 0.0).getOrElse(1.0) * everyui.theme.UiScale()
  /** The app drawn `factor` times its size (everyui.theme.UiScale): the root scaled from its top left. */
  def setUiScale(factor: Double): Unit = if (Hop.offThread) Hop(() => setUiScale(factor)) else Host.scaleRoot(factor)

  /** `--freeze=<seconds>`: step the animation that far on a virtual clock and stop (tools/check.sh). Negative when
    * absent. */
  def freezeSeconds(): Double = if (launchWords("freeze")) Host.freeze else -1.0

  /** No other apps to know of here. */
  def installedApps(ids: List[String]): List[String] = Nil

  /** No media servers to find from here (the JVM could ask as Android does, but nothing here wants it yet). */
  def findMediaServers(seconds: Double, found: List[everyui.MediaServer] => Unit): Unit = later(() => found(Nil))

  /** `--name=value` on the launch, or "". */
  def launchArg(name: String): String =
    if (!launchWords(name)) "" else relaunched.getOrElse(name, Host.args.getOrElse(name, ""))

  /** Which of the words a launch says count, by name (`path`, `debug`, the app's own), for `launchArg`, `onLaunch` and what
    * EveryUI itself reads (`freeze`, `debug` and the rest): every one until the app says otherwise, once, as the first
    * thing it does. The desktop's own options (`Desktop.launch`'s) are not
    * among them: they are read as it starts, from the command line alone. (0.1.126)
    *
    * {{{ Platform.launchWords = name => name == "path" || name == "data" }}} */
  var launchWords: String => Boolean = _ => true

  // what later launches told the app (`--tell=`), each value in the place of the one before it
  private var relaunched: Map[String, String] = Map.empty
  /** A launch of the app again told its parameters (`--tell=`, `everyui.window.Windows`): whether anything here hears. */
  private[everyui] def toldLaunch(params: Map[String, String]): Boolean = launchers.nonEmpty && {
    relaunched = relaunched ++ params
    launched(params)
    true
  }

  /** Each launch that reaches the app once it is running, with what it was launched with (a Roku's resume or deep
    * link, an Android intent). Here one that names what to tell (`--tell=data --data=…`), handed to the running app. */
  def onLaunch(f: Map[String, String] => Unit): () => Unit = {
    launchers = launchers :+ f
    () => launchers = launchers.filterNot(_ eq f)
  }

  /** The launch told, with those of its parameters that count (`launchWords`); not one that says nothing else. */
  def launched(params: Map[String, String]): Unit = {
    val counted = params.filter(p => launchWords(p._1))
    if (counted.nonEmpty || params.isEmpty) launchers.foreach(f => f(counted))
  }

  private var launchers: List[Map[String, String] => Unit] = Nil

  /** Exit the process (a demo that is done). */
  def quit(): Unit = {
    javafx.application.Platform.exit()
    System.exit(0)
  }

  // the same in every locale: digits and the ISO calendar
  private val localFormat = java.time.format.DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss", java.util.Locale.ROOT)

  /** `millis` since the epoch as local `yyyy-MM-dd HH:mm:ss`. */
  def localDateTime(millis: Long): String =
    java.time.LocalDateTime.ofInstant(java.time.Instant.ofEpochMilli(millis), java.time.ZoneId.systemDefault())
      .format(localFormat)

  /** How far the device's clock is ahead of UTC at `millis`, in milliseconds (everyui.date.LocalClock keeps it). */
  def zoneOffset(millis: Long): Long =
    java.time.ZoneId.systemDefault().getRules.getOffset(java.time.Instant.ofEpochMilli(millis)).getTotalSeconds * 1000L

  /** The first moment after `millis` the zone's offset changes, from its rules; Long.MaxValue where it never does. */
  def zoneChangeAfter(millis: Long): Long =
    Option(java.time.ZoneId.systemDefault().getRules.nextTransition(java.time.Instant.ofEpochMilli(millis)))
      .fold(Long.MaxValue)(_.toEpochSecond * 1000L)

  /** No page to be served from: an app names its server (`--live=`). */
  def webSocketOrigin(): String = ""
  /** Where this app's server is, to resolve its relative URLs against: nothing here comes from a server, so what the app
    * set as the setting "everyui.origin" ("https://example.com"), else "". */
  def origin(): String = setting("everyui.origin")

  /** The frozen frame is complete: save it if asked to (`--screenshot`). */
  def frozen(): Unit = Host.frozen()

  /** Called whenever the window changes size. */
  /** Every key in the window, by the web's name, pressed or released. */
  def onKey(f: (String, Boolean) => Boolean): Unit = {
    def hear(e: KeyEvent, pressed: Boolean): Unit = {
      held = everyui.event.Modifiers(e.isControlDown, e.isMetaDown, e.isAltDown, e.isShiftDown)
      embedded = Host.embedOf(e.getTarget)
      option = Host.optionOf(e)
      if (pressed) typesNothing = false
      // JavaFX says nothing of a repeat: a press of a key already down is one
      repeating = if (pressed) !down.add(e.getCode) else { down.remove(e.getCode); false }
      // a press timed to the frame that answers it, where it is measured
      if (pressed && everyui.perf.Perf.on) everyui.perf.Perf.keyed()
      // a chord of the history's (Alt+Left) by the name of the key made for it, where nothing that types has the key
      val name = everyui.app.History.named(Host.keyName(e))
      try if (f(name, pressed) || (pressed && untaken(name))) {
        e.consume()
        // a Mac's JavaFX types the character all the same, the press taken or not
        if (pressed && option.types.nonEmpty && everyui.keymap.Keymap.ran) typesNothing = true
      }
      // the embed is the one this key was meant for, and no other: a key sent later from anywhere else (a key given
      // back, one a test sends) is nobody's embed's, nor a repeat
      finally {
        embedded = ""
        repeating = false
        option = everyui.event.OptionKey.none
      }
    }
    keysHeard = Some((e: KeyEvent, pressed: Boolean) => hear(e, pressed))
    // a mouse's back and forward buttons are keys, BrowserBack (which is Back) and BrowserForward, heard over anything
    // in the window, a web view included, and never an embed's; nor are they a press on what is under the pointer
    def side(e: MouseEvent): Unit = {
      val name = e.getButton match {
        case javafx.scene.input.MouseButton.BACK => "BrowserBack"
        case javafx.scene.input.MouseButton.FORWARD => "BrowserForward"
        case _ => ""
      }
      if (name.nonEmpty) {
        e.consume()
        if (e.getEventType != MouseEvent.MOUSE_CLICKED) {
          held = everyui.event.Modifiers(e.isControlDown, e.isMetaDown, e.isAltDown, e.isShiftDown)
          embedded = ""
          val pressed = e.getEventType == MouseEvent.MOUSE_PRESSED
          if (!f(name, pressed) && pressed) untaken(name)
        }
      }
    }
    sidesHeard = Some((e: MouseEvent) => side(e))
    hearIn(FxWindow.current)
  }

  // a mouse's side buttons, as `onKey` hears them
  private var sidesHeard: Option[MouseEvent => Unit] = None
  /** The keys and a mouse's side buttons heard in window `w`'s scene, as in every window's, once the app has asked for
    * them (`onKey`): a window opened in this process hears them from its first. */
  private[everyui] def hearIn(w: FxWindow): Unit = if (!w.keysHeard && w.scene != null) keysHeard.foreach { h =>
    w.keysHeard = true
    val scene = w.scene
    // a key let go while the window is not the one in front is never released here
    def watch(s: javafx.stage.Window): Unit = if (s != null) s.focusedProperty.addListener((_, _, now) => if (!now) down.clear())
    watch(scene.getWindow)
    scene.windowProperty.addListener((_, _, s) => watch(s))
    // each heard as the window it came to, acting (a filter of an event's own type is heard before one of all input)
    scene.addEventFilter(KeyEvent.KEY_PRESSED, (e: KeyEvent) => {
      everyui.Window.act(w.window)
      h(e, true)
    })
    scene.addEventFilter(KeyEvent.KEY_RELEASED, (e: KeyEvent) => {
      everyui.Window.act(w.window)
      h(e, false)
    })
    scene.addEventFilter(KeyEvent.KEY_TYPED, (e: KeyEvent) => if (typesNothing) e.consume())
    sidesHeard.foreach(side => List(MouseEvent.MOUSE_PRESSED, MouseEvent.MOUSE_RELEASED, MouseEvent.MOUSE_CLICKED)
      .foreach(kind => scene.addEventFilter(kind, (e: MouseEvent) => {
        everyui.Window.act(w.window)
        side(e)
      })))
  }

  // how the keys are heard, once the app has asked for them (`onKey`): for each window's scene, the main one's and
  // any other (a tray icon's popover)
  private var keysHeard: Option[(KeyEvent, Boolean) => Unit] = None
  /** The keys in another window's `scene` heard as the main window's are. */
  private[everyui] def hearKeysIn(scene: Scene): Unit = keysHeard.foreach { h =>
    scene.addEventFilter(KeyEvent.KEY_PRESSED, (e: KeyEvent) => h(e, true))
    scene.addEventFilter(KeyEvent.KEY_RELEASED, (e: KeyEvent) => h(e, false))
    scene.addEventFilter(KeyEvent.KEY_TYPED, (e: KeyEvent) => if (typesNothing) e.consume())
  }
  // whether the last key pressed ran a command with Option, so the character it types is not to be typed
  private var typesNothing = false
  private var held = everyui.event.Modifiers(false, false, false, false)
  private var button = 0

  /** The button of the pointer event being reported: 0 the primary, 1 the middle, 2 the secondary. */
  def pointerButton(): Int = button
  private var finger = false
  /** Whether the pointer event being reported is a finger on a touch screen (`PointerEvent.finger`). */
  def pointerFinger(): Boolean = finger
  /** Which of the window's pointer events is being reported: the same number for each node one climbs through (by the
    * pick JavaFX makes once for it and copies with it), a new one for the next; -1 where it cannot be told (a wheel, a
    * menu), so a moment's time stands for it (`Pointer.blocks`). */
  def pointerEvent(): Long = pointerSerial
  private var pointerSerial = -1L
  private var pointerSerials = 0L
  private var lastPick: AnyRef = null
  private[render] def pointedEvent(pick: AnyRef): Unit = {
    if (!(pick eq lastPick)) {
      lastPick = pick
      pointerSerials += 1
    }
    pointerSerial = pointerSerials
  }

  /** A pointer event about to be heard: its button, the modifiers held with it, and whether a finger made it. */
  private[render] def pointed(pressed: Int, ctrl: Boolean, meta: Boolean, alt: Boolean, shift: Boolean,
                              touched: Boolean = false): Unit = {
    held = everyui.event.Modifiers(ctrl, meta, alt, shift)
    button = pressed
    finger = touched
    // which event it is is told after, where it can be (`pointedEvent`)
    pointerSerial = -1L
  }
  /** The modifiers held with the key being reported. */
  def modifiers(): everyui.event.Modifiers = held
  private var option = everyui.event.OptionKey.none
  /** What Option makes of the key being reported, on a Mac (`Host.optionOf`). */
  def optionKey(): everyui.event.OptionKey = option
  // the keys down now, as their presses and releases have told
  private val down = scala.collection.mutable.Set.empty[javafx.scene.input.KeyCode]
  private var repeating = false
  /** Whether the key being reported is one held down repeating: pressed again without being released. */
  def keyRepeat(): Boolean = repeating
  /** Whether the key being reported belongs to an input method composing words: never, since JavaFX hands those to the
    * field as input method events rather than keys. */
  def keyComposing(): Boolean = false
  private var embedded = ""
  /** The embed the key being reported is meant for, "" for none (`Host.embedOf`). */
  def keyEmbed(): String = embedded
  /** Whether shortcuts are made with Command rather than Ctrl here: on a Mac. */
  def commandKey(): Boolean = sys.props("os.name").toLowerCase.contains("mac")

  def onResize(f: () => Unit): Unit = {
    // the window acting's
    Host.scene.widthProperty.addListener((_: javafx.beans.Observable) => f())
    Host.scene.heightProperty.addListener((_: javafx.beans.Observable) => f())
  }

  /** A number from 0 up to 1, at random. */
  def random(): Double = math.random()
  def sqrt(x: Double): Double = math.sqrt(x)
  def pow(x: Double, y: Double): Double = math.pow(x, y)
  def sin(x: Double): Double = math.sin(x)
  def cos(x: Double): Double = math.cos(x)

  /** A site-absolute path: the app's own file under `assets` where it has one, else its server's (`Host.address`). */
  def resolvePath(path: String): String =
    if (path.startsWith("/") && !path.startsWith("//")) Host.address(path)
    else new File(Host.assets, path).toURI.toString

  /** The picture at `uri` as `across` by `down` cells, each its average colour (0xRRGGBB, row by row): what words over
    * it are judged against (`everyui.access.Access`). Each cell averages an 8 by 8 spread of its pixels, so a star
    * does not make a cell. Nothing where it will not load. */
  def pictureCells(uri: String, across: Int, down: Int, read: List[Int] => Unit): Unit = Host.imageThen(uri) { image =>
    val (w, h) = if (image == null || image.isError) (0.0, 0.0) else (image.getWidth, image.getHeight)
    val pixels = if (w <= 0.0 || h <= 0.0) null else image.getPixelReader
    if (pixels == null) read(Nil)
    else read((0 until across * down).toList.map { cell =>
      val (cx, cy) = (cell % across, cell / across)
      var (r, g, b) = (0, 0, 0)
      for (j <- 0 until 8; i <- 0 until 8) {
        val x = math.min(w.toInt - 1, ((cx + (i + 0.5) / 8.0) * w / across).toInt)
        val y = math.min(h.toInt - 1, ((cy + (j + 0.5) / 8.0) * h / down).toInt)
        val argb = pixels.getArgb(x, y)
        r += (argb >> 16) & 0xff
        g += (argb >> 8) & 0xff
        b += argb & 0xff
      }
      ((r / 64) << 16) | ((g / 64) << 8) | (b / 64)
    })
  }

  /** Load `uri` and report its natural size (an SVG's own, `Host.natural`): at once from a file, once it arrives from
    * the network, 0 x 0 if it cannot be had or decoded (`Host.imageThen`). */
  def loadImage(uri: String, loaded: (Double, Double) => Unit): Unit = Host.imageThen(uri) { image =>
    if (image == null || image.isError) {
      // one the server says is not there (404, 410), or no such file, is asked again only a few times (PictureLoad)
      if (image != null && Host.notThere(image.getException)) everyui.image.PictureLoad.missing(uri)
      if (image != null) Host.refusal(image.getException).foreach(s => everyui.image.PictureLoad.refused(uri, s))
      loaded(0.0, 0.0)
    }
    else {
      val (w, h) = Host.natural(uri, image)
      loaded(w, h)
    }
  }

  /** Bundled faces load synchronously from the assets directory. */
  def loadFont(family: String, weight: Int, loaded: () => Unit): Unit = {
    Host.font(Faces(family, weight), 24.0)
    loaded()
  }

  def whenFontsReady(f: () => Unit): Unit = f()

  /** Run `tick` once per JavaFX pulse. */
  /** Frames as the platform measured them: not here, where the app times its own frames instead. */
  def frameTimings(f: (Double, Double) => Unit): Boolean = false
  /** Frames on demand (`everyui.task.Frames`): the app asks for each frame it needs, and JavaFX pulses only when its
    * scene changes while it needs none. */
  def framesOnDemand(): Boolean = true
  /** `f` once, on the next JavaFX pulse. */
  def nextFrame(f: () => Unit): Unit = FrameTimer.next(f)
  def animate(tick: () => Unit): Unit = {
    val timer = new AnimationTimer {
      override def handle(now: Long): Unit = tick()
    }
    timer.start()
  }
}
