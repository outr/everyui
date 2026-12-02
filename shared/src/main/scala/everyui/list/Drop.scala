package everyui.list

import everyui.component.Component
import everyui.file.PickedFile

/** Rows dropped, or about to be: the list or tree they came from (`from`), their keys, and where they would go, against
  * the row `target` (none in an empty list) at `position`. The target list's `accepts` decides whether it may land,
  * and its `dropped` hears it land.
  *
  * Files from outside the app, where the list takes them (`VirtualList.takeFiles`, `Tree.takeFiles`), come the same
  * way, `outside`: `from` is the list itself and there are no keys; `files` are what landed (none while they are only
  * held over it: a browser says what is dragged only once it lands). */
case class Drop(from: Component, keys: List[String], target: Option[String], position: DropPosition,
                outside: Boolean = false, files: List[PickedFile] = Nil)
