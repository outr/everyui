package everyui.render

import android.net.Uri
import androidx.media3.datasource.{DataSource, DataSpec, TransferListener}

/** What a video on a pinned origin is read through: `network` (`PinnedMediaCalls`, which asks that origin alone) for
  * everything, but for what is on the device, `device`, and there only a key or a part written into its address
  * (`data:`) and the caption files the app gave itself. A playlist from a server so names no file of the app's. */
class HeldDataSource(network: DataSource, device: DataSource, captions: () => List[String]) extends DataSource {
  private var reading: DataSource = network

  override def addTransferListener(listener: TransferListener): Unit = {
    network.addTransferListener(listener)
    device.addTransferListener(listener)
  }

  override def open(spec: DataSpec): Long = {
    reading = if (HeldDataSource.onDevice(spec.uri.toString, captions())) device else network
    reading.open(spec)
  }

  override def read(buffer: Array[Byte], offset: Int, length: Int): Int = reading.read(buffer, offset, length)
  override def getUri: Uri = reading.getUri
  override def getResponseHeaders: java.util.Map[String, java.util.List[String]] = reading.getResponseHeaders
  override def close(): Unit = reading.close()
}

object HeldDataSource {
  private val local = List("file", "content", "asset", "android.resource", "rawresource")

  /** Whether `address` is read from the device: a `data:` address, or one of `captions` that is a file here. */
  def onDevice(address: String, captions: List[String]): Boolean = {
    val colon = address.indexOf(':')
    val scheme = if (colon < 0) "" else address.substring(0, colon).toLowerCase
    scheme == "data" || (captions.contains(address) && (scheme.isEmpty || local.contains(scheme)))
  }

  class Factory(network: DataSource.Factory, device: DataSource.Factory, captions: () => List[String])
    extends DataSource.Factory {
    override def createDataSource(): DataSource =
      new HeldDataSource(network.createDataSource(), device.createDataSource(), captions)
  }
}
