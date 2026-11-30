import sbt.util.{ActionResult, DiskActionCacheStore, Digest, UpdateActionResultRequest}
import sbt.internal.util.codec.ActionResultCodec.given
import sjsonnew.support.scalajson.unsafe.{CompactPrinter, Converter}
import xsbti.FileConverter

import java.io.{IOException, InputStream}
import java.nio.ByteBuffer
import java.nio.file.{Files, Path, StandardCopyOption}

/** sbt 2's disk cache, safe for several builds at once (`localCacheDirectory` shared between clones: lowsbt's
  * EVERYUI_SBT_CACHE). sbt's own writes a blob of the store in place, so a second build putting the same blob while
  * another reads it, or runs a jar it is linked to (a target's outputs are links into the store), could see it cut
  * short; and it writes an action's entry in place too. Here each is written beside its place and renamed over it,
  * which is atomic on one file system: a reader sees the whole old file or the whole new one. And `cleanFull`, which
  * would empty the store under every other build using it, leaves it: delete the directory by hand when nothing runs. */
class SharedDiskCache(base: Path, converter: FileConverter) extends DiskActionCacheStore(base, converter) {
  override def clear(): Unit =
    System.err.println("[warn] cleanFull leaves the shared cache " + base + " (other builds use it): delete it when none runs")

  private def complete(file: Path, digest: Digest): Boolean =
    try Files.exists(file) && Digest.sameDigest(file, digest)
    catch { case _: IOException => false }

  /** `write` into a file beside `to`, then renamed over it. */
  private def atomically(to: Path)(write: Path => Unit): Path = {
    val tmp = Files.createTempFile(to.getParent, ".put-", ".tmp")
    try {
      write(tmp)
      Files.move(tmp, to, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
    } finally Files.deleteIfExists(tmp)
    to
  }

  override def putBlob(blob: Path, digest: Digest): Path = {
    val cas = toCasFile(digest)
    if (complete(cas, digest)) cas
    else atomically(cas)(tmp => Files.copy(blob, tmp, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.COPY_ATTRIBUTES))
  }

  override def putBlob(input: InputStream, digest: Digest): Path = {
    val cas = toCasFile(digest)
    if (complete(cas, digest)) cas
    else atomically(cas)(tmp => Files.copy(input, tmp, StandardCopyOption.REPLACE_EXISTING))
  }

  override def putBlob(input: ByteBuffer, digest: Digest): Path = {
    val cas = toCasFile(digest)
    if (complete(cas, digest)) cas
    else {
      input.flip()
      val bytes = new Array[Byte](input.remaining())
      input.get(bytes)
      atomically(cas)(tmp => Files.write(tmp, bytes))
    }
  }

  override def put(request: UpdateActionResultRequest): Either[Throwable, ActionResult] =
    try {
      val ac = acBase.resolve(request.actionDigest.toString.replace("/", "-"))
      val refs = putBlobsIfNeeded(request.outputFiles).toVector
      val result = ActionResult(refs, Some(storeName), request.exitCode)
      val json = CompactPrinter(Converter.toJsonUnsafe(result))
      atomically(ac)(tmp => Files.writeString(tmp, json))
      Right(result)
    } catch { case e: IOException => Left(e) }
}
