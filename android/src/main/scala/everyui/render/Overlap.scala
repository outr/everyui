package everyui.render

/** Whether what a node draws lies over other things it draws, for Android's `hasOverlappingRendering` ([[NodeGroup]],
  * [[OutlinedText]]).
  *
  * Android draws a view seen through (an alpha below 1) whose drawing overlaps itself into a layer of its own and fades
  * that, so nothing in it shows through another part of it. That layer is the view's own size in its own units, and
  * EveryUI's render root is scaled by the display's density (`Host.scaleRoot`, 2.6 on a phone): the layer was drawn at a
  * third of the pixels it is shown at and stretched, and words in a node seen through were soft and smeared (Voidcraft's
  * transcript, a `MarkdownView` at 0.72 on a Pixel Fold) while those beside it at full opacity were sharp. A view that
  * says its drawing does not overlap is faded a draw at a time instead, straight onto the screen at its own pixels.
  *
  * So a node says it overlaps only where it does, by what it is made of:
  *  - words (a text node) overlap nothing, a code span's wash under its letters included: faded a draw at a time, the
  *    wash shows faintly through the letters on it, where a layer fades the two together, which is far less than the
  *    softening a layer's stretch gives every letter. Words with an edge round them (`OutlinedText`) or a shadow under
  *    them do overlap, the letters drawn over their own edge;
  *  - a ground (a fill, a gradient or an edge a node paints under what it holds, or a picture) overlaps what has a ground
  *    of its own over it: a card on a panel, a picture on a fill, each of which would show the one under it through at
  *    a part opacity. Words on a ground are taken as words on a wash are;
  *  - children whose boxes cross overlap where either paints a ground: words beside words draw only letters, which lie
  *    over one another only where their lines are laid out over one another, and a line whose box reaches a pixel
  *    into the next (its font taller than its line) is not taken to overlap it;
  *  - anything else (a field, a drawing, a web page, a video, an embed), anything raised (a shadow), blurred or faded at
  *    its edges, overlaps, as Android takes every view to unless told: drawn in a layer, faded correctly if softer.
  *
  * What it is made of is read from the views as they are, a group's children and theirs to a limit
  * (`NodeGroup.overlapBudget` views), past which a group is taken to overlap. */
object Overlap {
  /** It paints a ground of its own: a fill, a gradient, an edge or a picture, which what lies over it shows through. */
  final val Ground: Int = 1
  /** Something it draws lies over something else it draws. */
  final val Overlaps: Int = 2

  /** Whether `kind` overlaps. */
  def overlaps(kind: Int): Boolean = (kind & Overlaps) != 0

  /** A text node's kind: overlapping where its letters are drawn over an edge or a shadow of their own, on a ground
    * where it paints one. */
  def text(grounded: Boolean, outlined: Boolean, shadowed: Boolean, blurred: Boolean): Int =
    (if (outlined || shadowed || blurred) Overlaps else 0) | (if (grounded) Ground else 0)

  /** A picture's kind: a ground, overlapping where it is drawn over a ground of its own (a rounded box's fill under
    * it) or blurred past its box. */
  def picture(grounded: Boolean, blurred: Boolean): Int = Ground | (if (grounded || blurred) Overlaps else 0)

  /** A group's kind: from whether it paints a ground of its own (`ownGround`), the kinds of the first `count` of what it
    * holds that are drawn (`kinds`), and whether any two of their boxes cross (`crosses`, as the method of that name finds it). It overlaps where
    * they cross, where any of them overlaps within itself, or where its ground lies under one with a ground of its own;
    * it has a ground where it or anything in it paints one. */
  def group(ownGround: Boolean, kinds: Array[Int], count: Int, crosses: Boolean): Int = {
    var overlapping = crosses
    var ground = ownGround
    var i = 0
    while (i < count) {
      val k = kinds(i)
      if ((k & Overlaps) != 0) overlapping = true
      if ((k & Ground) != 0) {
        if (ownGround) overlapping = true
        ground = true
      }
      i += 1
    }
    (if (overlapping) Overlaps else 0) | (if (ground) Ground else 0)
  }

  /** Whether any two of the first `count` boxes in `boxes` (four to a box: left, top, right, bottom), one of them at least
    * with a ground by its kind in `kinds`, cover the same place by more than `slack` across and down, so that two boxes
    * one under the other, which meet at a rounded pixel, do not cross. Looked through from the top down (a column's boxes, the usual case, are already in
    * order, so the sort costs a pass), each box against those that start above its bottom: a column of any length is
    * looked through once, not box against box. A box less than `slack` wide or tall crosses nothing. */
  def crosses(boxes: Array[Float], kinds: Array[Int], count: Int, slack: Float): Boolean = {
    val order = new Array[Int](count)
    var n = 0
    var i = 0
    while (i < count) {
      if (boxes(i * 4 + 2) - boxes(i * 4) > slack && boxes(i * 4 + 3) - boxes(i * 4 + 1) > slack) {
        // in by its top, after every box that starts no lower (insertion: no moves for a column already in order)
        val top = boxes(i * 4 + 1)
        var at = n
        while (at > 0 && boxes(order(at - 1) * 4 + 1) > top) {
          order(at) = order(at - 1)
          at -= 1
        }
        order(at) = i
        n += 1
      }
      i += 1
    }
    var crossed = false
    var a = 0
    while (!crossed && a < n) {
      val p = order(a) * 4
      var b = a + 1
      // (those after it start no higher: once one starts within `slack` of its bottom, so do all the rest)
      while (!crossed && b < n && boxes(order(b) * 4 + 1) < boxes(p + 3) - slack) {
        val q = order(b) * 4
        if (((kinds(order(a)) | kinds(order(b))) & Ground) != 0 && boxes(q) < boxes(p + 2) - slack &&
          boxes(p) < boxes(q + 2) - slack) crossed = true
        b += 1
      }
      a += 1
    }
    crossed
  }
}
