package everyui.probe

import scala.scalanative.unsafe.*

/** The probe's stand-in for the Qt layer (probe_layer.cpp), and the two calls of the layer's ABI it defines as the layer
  * does (everyui.h: eui_end, eui_quit), which the layer's exit (everyui_exit.cpp) calls. */
@extern
object ProbeLib {
  /** Qt's application and a window of words, shown: 0 where it started. */
  def probe_init(): CInt = extern
  /** Qt's events handled for a moment, the window drawn, before any loop. */
  def probe_settle(): Unit = extern
  /** `fn` called on Qt's thread, in its loop, after `ms` milliseconds. */
  def probe_after(ms: CInt, fn: CFuncPtr0[Unit]): Unit = extern
  /** Qt's loop, until it is asked to end; then the window and the application let go, as eui_run does. */
  def probe_run(): CInt = extern
  /** A handler of C's exit that lets Qt go (eui_end), registered now. */
  def probe_end_at_exit(): Unit = extern
  def eui_quit(): Unit = extern
  def eui_end(): Unit = extern
}
