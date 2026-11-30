package everyui.seam

import reactify.Var

/** Values found by a key the content names: a language's colouring by its name, a kind of block by its info string,
  * a link's handler by its scheme, a debug category by its name. EveryUI's own are `defaults`; the app registers its
  * own, a key it shares replacing EveryUI's while it is there, and the function `register` returns takes it away again
  * (putting back what it replaced). Keys are matched as they are given.
  *
  * {{{
  *   val undo = Highlight.languages.register("ansi")(AnsiColours)
  *   undo()                                         // EveryUI's own again, or none
  * }}} */
final class Registry[V](defaults: List[(String, V)] = Nil) {
  /** What is registered, by key: EveryUI's own and the app's. */
  val entries: Var[Map[String, V]] = Var(defaults.toMap)

  /** The value registered as `key`. */
  def apply(key: String): Option[V] = entries().get(key)

  /** `value` registered as `key`, in place of whatever was; the function returned takes it away, putting back what it
    * replaced, unless something has been registered as `key` since. */
  def register(key: String)(value: V): () => Unit = {
    val before = entries().get(key)
    entries @= entries().updated(key, value)
    () => if (entries().get(key).exists(_ == value)) before match {
      case Some(b) => entries @= entries().updated(key, b)
      case None => entries @= entries() - key
    }
  }

  /** EveryUI's own again, and nothing of the app's. */
  def reset(): Unit = entries @= defaults.toMap
}
