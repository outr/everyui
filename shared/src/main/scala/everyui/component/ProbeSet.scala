package everyui.component

/** A container of probes one `TextProbes` made (`host`), in whose children it stays, kept on a `ProbeShelf` for others
  * to measure in where it is: its probes, what hears each (two for each), whom it is lent to now (none: null), and
  * since when it has been idle. */
private[component] final class ProbeSet(val host: TextProbes, val box: Container, var probes: Vector[RichText],
                                        var heards: Vector[ProbeHeard[?]]) {
  var lentTo: TextProbes = null
  var idleSince: Double = 0.0
}
