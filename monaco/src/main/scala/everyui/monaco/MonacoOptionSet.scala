package everyui.monaco

import fabric.*

/** A set of Monaco options as a case class of optional fields, named as Monaco names them: what is not set is left
  * out, so an update changes only what it sets. `raw` adds any option Monaco has that is not typed here, winning
  * over the fields. */
trait MonacoOptionSet extends Product {
  def raw: Json

  // (each but `raw` an Option, taken as one: a pattern could not tell one from its value on an Apple device)
  def toJson: Json = Wire.merge(fabric.obj(productElementNames.zip(productIterator).toList.filter(_._1 != "raw").flatMap { (name, set) =>
    set.asInstanceOf[Option[Any]].map(value => name -> MonacoOptionSet.value(value))
  }*), raw)
}

object MonacoOptionSet {
  /** An option's value as Monaco takes it. */
  def value(v: Any): Json = v match {
    case b: Boolean => bool(b)
    case i: Int => num(i)
    case d: Double => num(d)
    case s: String => str(s)
    case e: MonacoEnum => str(e.wire)
    case o: MonacoOptionSet => o.toJson
    case j: Json => j
    case l: List[?] => arr(l.map(value)*)
    case m: Map[?, ?] => fabric.obj(m.toList.map { case (k, x) => k.toString -> value(x) }*)
    case other => str(other.toString)
  }
}
