package everyui.worker

import scala.scalajs.js
import scala.scalajs.js.typedarray.Uint8Array

/** Bytes posted between the page and a worker are moved, never copied: their buffer goes with them (the sender's
  * array is left empty, detached). An array that is a view of only part of its buffer is copied first, so the rest of
  * that buffer, which the sender may still be using, stays where it is; one over a `SharedArrayBuffer` is shared, as
  * it is. */
private[worker] object WorkerTransfer {
  /** The bytes to post for `bytes`, and what to move with them. */
  def sendable(bytes: Uint8Array): (Uint8Array, js.Array[js.Any]) = {
    val buffer = bytes.buffer
    // (a bare SharedArrayBuffer is a ReferenceError on a page not cross-origin isolated, which has none)
    val shared = js.typeOf(js.Dynamic.global.SharedArrayBuffer) != "undefined" &&
      js.special.instanceof(buffer, js.Dynamic.global.SharedArrayBuffer)
    if (shared) (bytes, js.Array())
    else if (bytes.byteOffset == 0 && bytes.byteLength == buffer.byteLength) (bytes, js.Array(buffer))
    else {
      val copy = new Uint8Array(bytes.length)
      copy.set(bytes)
      (copy, js.Array(copy.buffer))
    }
  }

  /** `message` posted through `to` (a worker, or the worker's own global) with `bytes` moved. */
  def post(to: js.Dynamic, message: js.Object, moved: js.Array[js.Any]): Unit = {
    if (moved.length == 0) to.postMessage(message) else to.postMessage(message, moved)
    ()
  }
}
