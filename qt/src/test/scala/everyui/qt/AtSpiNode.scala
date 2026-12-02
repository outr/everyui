package everyui.qt

/** An object of an app's accessibility tree as an AT-SPI reader finds it: the app's bus name and the object's path. */
case class AtSpiNode(bus: String, path: String)
