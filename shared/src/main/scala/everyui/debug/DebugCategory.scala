package everyui.debug

/** What `Debug` logs, a category at a time: each named in `EVERYUI_DEBUG`, `--debug=`, `?debug=` and
  * `Debug.enable` by its name in lower case (`perf`, `memory`, ...), `all` for every one. */
enum DebugCategory {
  /** Frames and layout: each slow frame with its update, layout, measure and draw time and what asked for it, and a
    * window's frames. */
  case Perf
  /** The heap and its collections, the components alive by kind, those made and disposed of, those left undisposed,
    * and large allocations (pictures decoded, big bodies and frames) with their owner. */
  case Memory
  /** The threads of the process by name, with what each is for, its pool and its CPU. */
  case Threads
  /** What wakes the app: the frame loop woken by source, timers and calls posted by where they were asked, motions
    * started, stopped and running out of sight, and the platform's own loop where it can say. */
  case Events
  /** Each request with its sizes and time, and each socket's frames, through EveryUI's network module. */
  case Network
  /** A line every `Debug.every` seconds: frames a second, wakeups a second, the heap, the components alive. */
  case Summary
}
