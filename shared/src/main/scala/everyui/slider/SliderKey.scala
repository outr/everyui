package everyui.slider

/** What a slider's key commands (`Slider.keys`, `RangeSlider.keys`) act on: one value along `scale` (a slider's, or one
  * of a range's thumbs), where it is `now`, whether the slider stands `vertical`, what sets it (`to`, which keeps a
  * range's thumbs apart and says the change is done), and the other thumb to go to, where there is one. */
final class SliderKey(val scale: SliderScale, val now: Double, val vertical: Boolean, val to: Double => Unit,
                      val other: Option[() => Unit])
