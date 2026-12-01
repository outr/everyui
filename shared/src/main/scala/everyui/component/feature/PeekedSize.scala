package everyui.component.feature

import everyui.component.Component

/** A component's size where the platform reads its sizes in a batch (the web): one that follows the measured size,
  * asked for out of the page and not read since, is read as it is read (`MeasuredFeature.peek`). */
private[feature] class PeekedSize(of: Component, inWidth: Boolean) extends ComponentSize(of, inWidth) {
  override def get: Double = {
    val set = super.get
    if (explicit) set else component.measured.peek(across, set)
  }
}
