package everyui.markdown

import everyui.seam.{ActionProvider, Actions}
import reactify.*

/** The older form of a list of block actions' providers (`MarkdownView.blockActions`, a view's `blockActions`): the
  * providers of `actions` as functions (`MarkdownBlock => List[BlockAction]`), both ways. Set, `actions` holds a provider
  * for each function given (`BlockAction.copyCode` and `copyQuote` as "copy.code" and "copy.quote", any other as one of
  * its own); changed, this follows it, each provider given back as the function it was made from, so a list read,
  * filtered and set again (`filterNot(_ == BlockAction.copyQuote)`) does what it did. */
private[markdown] final class BlockActionsAlias(actions: Actions[MarkdownBlock]) {
  // each provider made from a function, with it: only those in the list now
  private var made: List[(ActionProvider[MarkdownBlock], MarkdownBlock => List[BlockAction])] = Nil
  private var count = 0
  // while one side is being set from the other
  private var syncing = false

  /** The providers as functions. */
  val functions: Var[List[MarkdownBlock => List[BlockAction]]] = Var(actions.providers.get.map(functionOf))

  private def functionOf(p: ActionProvider[MarkdownBlock]): MarkdownBlock => List[BlockAction] =
    if (p eq BlockAction.codeProvider) BlockAction.copyCode
    else if (p eq BlockAction.quoteProvider) BlockAction.copyQuote
    else made.find(_._1 eq p) match {
      case Some(pair) => pair._2
      case None =>
        val f: MarkdownBlock => List[BlockAction] = b => BlockAction.buttonsOf(p, b)
        made = (p, f) :: made
        f
    }

  private def providerOf(f: MarkdownBlock => List[BlockAction]): ActionProvider[MarkdownBlock] =
    if (f eq BlockAction.copyCode) BlockAction.codeProvider
    else if (f eq BlockAction.copyQuote) BlockAction.quoteProvider
    else made.find(_._2 eq f) match {
      case Some(pair) => pair._1
      case None =>
        count += 1
        val p = ActionProvider[MarkdownBlock]("blockActions." + count.toString, b => f(b).map(_.toAction))
        made = (p, f) :: made
        p
    }

  // only what the list holds now kept
  private def prune(now: List[ActionProvider[MarkdownBlock]]): Unit =
    if (made.nonEmpty) made = made.filter(pair => now.exists(_ eq pair._1))

  functions.attach { list =>
    if (!syncing) {
      syncing = true
      try {
        val now = list.map(providerOf)
        prune(now)
        actions.providers @= now
      }
      finally syncing = false
    }
  }
  actions.providers.attach { now =>
    if (!syncing) {
      syncing = true
      try {
        val list = now.map(functionOf)
        prune(now)
        functions @= list
      }
      finally syncing = false
    }
  }
}
