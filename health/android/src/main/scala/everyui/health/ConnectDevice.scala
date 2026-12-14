package everyui.health

/** A record's device as Health Connect gives it (its Device): the kind as Health Connect's code, and the manufacturer
  * and model where the writing app gave them. */
case class ConnectDevice(kind: Int, manufacturer: Option[String], model: Option[String])
