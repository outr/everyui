package everyui.render

import everyui.component.MediaCue
import everyui.text.TextRun

/** The subtitles AVPlayer hands over (uiMediaCueList, swift/runtime/PlayRuntime.swift) as the app is given them: of each,
  * how far down the picture it is, how its lines are set, how many runs it has, and of each run its words, its weight,
  * whether it is italic and its colour. */
object AppleCues {
  def read(said: List[String]): List[MediaCue] =
    if (said.size < 3) Nil
    else {
      val runs = said(2).toIntOption.getOrElse(0)
      val line = said.head.toDoubleOption.getOrElse(-1.0)
      val cue = MediaCue(
        List.tabulate(runs) { i =>
          val at = 3 + i * 4
          TextRun(said(at), weight = said(at + 1).toIntOption.getOrElse(0), italic = said(at + 2) == "italic",
            color = said(at + 3))
        },
        line = line, lineAnchor = if (line < 0.0) MediaCue.End else MediaCue.Start, align = said(1))
      cue :: read(said.drop(3 + runs * 4))
    }
}
