package everyui.worker

import scala.scalajs.js
import scala.scalajs.js.typedarray.Uint8Array

/** What the page posts its worker for each ask (`Worker.ask`): its `id`, which the reply carries back, the operation
  * `op`, and its `bytes`, transferred. */
trait WorkerRequest extends js.Object {
  val id: Int
  val op: String
  val bytes: Uint8Array
}
