package everyui.file

/** Files from outside the app landed on a drop target (`Files.dropTargetAt`), and where: the point in the target's own
  * coordinates. */
case class FileDrop(files: List[PickedFile], at: DropPoint)
