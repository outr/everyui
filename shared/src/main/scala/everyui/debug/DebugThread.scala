package everyui.debug

/** A thread of the process (`DebugProbe.threads`): its name as the system has it, an `id` that tells two of one name
  * apart, the CPU it has used so far in ms and the context switches it has made (-1 where the platform does not
  * say). */
case class DebugThread(name: String, id: String, cpuMs: Double, switches: Double)
