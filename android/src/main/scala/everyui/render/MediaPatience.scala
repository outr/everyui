package everyui.render

import androidx.media3.common.C
import androidx.media3.exoplayer.upstream.{DefaultLoadErrorHandlingPolicy, LoadErrorHandlingPolicy}
import everyui.network.PinnedFailure

/** How long a player goes on asking for what it failed to load: Media3's own waits, for no fewer than `tries` of them. A
  * pinned origin's refusal (`PinnedFailure`: its status, a wrong key, a redirect, another origin) is the end at once,
  * whatever was being loaded, with no other rendition or place tried for it: asked again as it was, it would be refused
  * again. Without `again` (`MediaSupport.retries`) so is every failure. */
class MediaPatience(tries: () => Int, again: Boolean = true) extends DefaultLoadErrorHandlingPolicy {
  private def last(info: LoadErrorHandlingPolicy.LoadErrorInfo): Boolean =
    !again || PinnedFailure.in(info.exception).nonEmpty

  override def getMinimumLoadableRetryCount(dataType: Int): Int = if (again) tries() else 0

  override def getRetryDelayMsFor(info: LoadErrorHandlingPolicy.LoadErrorInfo): Long =
    if (last(info)) C.TIME_UNSET else super.getRetryDelayMsFor(info)

  override def getFallbackSelectionFor(options: LoadErrorHandlingPolicy.FallbackOptions,
                                       info: LoadErrorHandlingPolicy.LoadErrorInfo): LoadErrorHandlingPolicy.FallbackSelection =
    if (last(info)) null else super.getFallbackSelectionFor(options, info)
}
