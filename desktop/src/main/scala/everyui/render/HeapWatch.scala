package everyui.render

import everyui.MemoryPressure

import java.lang.management.{ManagementFactory, MemoryNotificationInfo, MemoryPoolMXBean, MemoryType}
import javax.management.openmbean.CompositeData
import javax.management.{Notification, NotificationEmitter, NotificationListener}

/** The JVM's memory pressure: its tenured heap (the old generation, where what lives on ends up) watched with a
  * collection usage threshold, so what a collection leaves there past `moderate` of the most it may hold is a moderate
  * pressure, and past `critical` a critical one. Garbage not yet collected says nothing: the threshold is checked after
  * a collection. A JVM whose pools have no such threshold (a native image, some collectors) never tells. Told on the
  * JVM's notification thread: `tell` hands it to the thread that draws. */
object HeapWatch {
  /** The share of the tenured pool's most that, still in use after a collection, is a moderate pressure. */
  val moderate: Double = 0.85
  /** And a critical one. */
  val critical: Double = 0.95

  private var started = false

  /** The tenured pool watched from now on, once, `tell` told each pressure; whether it is watched. */
  def start(tell: MemoryPressure => Unit): Boolean = synchronized {
    if (!started) {
      started = true
      try tenured().exists(pool => watch(pool, tell))
      catch { case _: Throwable => false }
    }
    else true
  }

  /** The heap's pool that holds what lives on: one named as the old generation (G1's, Parallel's, Serial's, ZGC's and
    * Shenandoah's names for it) where there is one, else the largest that takes a collection usage threshold. */
  def tenured(): Option[MemoryPoolMXBean] = {
    val pools = ManagementFactory.getMemoryPoolMXBeans.toArray(new Array[MemoryPoolMXBean](0)).toList.filter(p =>
      p.getType == MemoryType.HEAP && p.isCollectionUsageThresholdSupported && p.getUsage != null && p.getUsage.getMax > 0L)
    val named = pools.find { p =>
      val n = p.getName.toLowerCase
      n.contains("old") || n.contains("tenured")
    }
    named.orElse(if (pools.isEmpty) None else Some(pools.maxBy(_.getUsage.getMax)))
  }

  /** What is in use, against the most the pool may hold, as a pressure. */
  def level(used: Long, max: Long): MemoryPressure =
    if (used.toDouble >= max.toDouble * critical) MemoryPressure.Critical else MemoryPressure.Moderate

  private def watch(pool: MemoryPoolMXBean, tell: MemoryPressure => Unit): Boolean = {
    val max = pool.getUsage.getMax
    pool.setCollectionUsageThreshold(math.max(1L, (max.toDouble * moderate).toLong))
    val emitter = ManagementFactory.getMemoryMXBean.asInstanceOf[NotificationEmitter]
    emitter.addNotificationListener(new NotificationListener {
      override def handleNotification(n: Notification, handback: AnyRef): Unit =
        if (n.getType == MemoryNotificationInfo.MEMORY_COLLECTION_THRESHOLD_EXCEEDED) n.getUserData match {
          case data: CompositeData =>
            val info = MemoryNotificationInfo.from(data)
            if (info.getPoolName == pool.getName) {
              val most = if (info.getUsage.getMax > 0L) info.getUsage.getMax else max
              tell(level(info.getUsage.getUsed, most))
            }
          case _ => ()
        }
    }, null, null)
    true
  }
}
