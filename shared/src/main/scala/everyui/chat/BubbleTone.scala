package everyui.chat

import everyui.Color

/** How a message's bubble is drawn as it stands (`Transcript.bubbleTone`): its `fill`, and its edge (`edge`, drawn
  * `edgeWidth` wide inside the box, so the words never move). */
final case class BubbleTone(fill: Color, edge: Color = Color.Clear, edgeWidth: Double = 0.0)
