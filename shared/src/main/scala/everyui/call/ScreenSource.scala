package everyui.call

/** A screen or a window that could be shared (`ScreenAsk.sources`): its `name` as the system gives it (a window's
  * title; a screen's may be empty), whether it is a `window`, and its place among those of its kind. */
case class ScreenSource(name: String, window: Boolean, index: Int)
