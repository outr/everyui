package everyui.component.feature

import everyui.component.Component
import everyui.component.types.SizeProperty

/** A component's width (`across`) or height (`SizeFeature`): written to its node, its width's changes told to it
  * (`Component.widthHeard`) by the size itself rather than by a function of each attached to it, and told the size the
  * component measures as it is read (`MeasuredFeature.set`), from the size last read as it is made. On the web, a size
  * that follows the measured one, asked for out of the page and not read since, is read as it is read
  * (MeasuredFeature.peek: `PeekedSize`); elsewhere a read is the value kept, as it was set, with nothing made: a
  * size read as a `Double` from a generic `get` was boxed at every read, every size read in every layout. */
private[feature] class ComponentSize(protected val component: Component, protected val across: Boolean)
  extends SizeProperty(null, ComponentSize.unwritten) {
  start(if (across) component.measured.setWidth else component.measured.setHeight)

  /** The size the component measures, as it is read. */
  private[feature] def measuredAs(d: Double): Unit = follow(d)

  override protected def writeTo(d: Double): Unit =
    if (across) component.node.setWidth(d) else component.node.setHeight(d)

  override protected def changed(): Unit = if (across) component.widthHeard()
}

object ComponentSize {
  /** A component's width (`across`) or height, as the platform reads its sizes. */
  def apply(component: Component, across: Boolean): ComponentSize =
    if (everyui.render.Platform.measuresInBatches) new PeekedSize(component, across)
    else new ComponentSize(component, across)

  /** Nothing: a component's size writes itself (`writeTo`). */
  val unwritten: Double => Unit = _ => ()
}
