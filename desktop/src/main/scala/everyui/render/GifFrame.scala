package everyui.render

/** One frame of a GIF as its file says it (`GifFile`): its box in the picture, whether its rows are interlaced, where in
  * the file its colours are and how many, the one that is clear (-1 for none), what is done with it before the next is
  * drawn (`GifCanvas`), how long it shows in ms, and where in the file its pixels are. */
private[render] final case class GifFrame(left: Int, top: Int, width: Int, height: Int, interlaced: Boolean, colours: Int,
                                          colourCount: Int, clear: Int, disposal: Int, delay: Double, data: Int)
