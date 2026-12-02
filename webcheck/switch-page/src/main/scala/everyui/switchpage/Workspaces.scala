package everyui.switchpage

/** The page's synthetic account, made to the shapes of Voidcraft's largest (everyui-web-switch-layout-cost.md): 58
  * conversations over four workspaces (some in every one), five to eight tabs a workspace, and a Folders tree of a few
  * dozen rows, its open folders' long file names cut to the sidebar; the third workspace has no folders, its tree
  * hidden. Everything is made from the index alone, so every run is the same. */
object Workspaces {
  val count: Int = 4
  val names: Vector[String] = Vector("OUTR", "DataWrangler", "Widge", "Voidcraft")
  private val personas = Vector("Ada", "Bo", "Cy", "Di", "Ed", "Flo", "Gus")
  private val topics = Vector("Release notes for the next minor version and the migration guide",
    "Player crash after resume from standby on the living room box",
    "Import wizard cuts the last column when the header is quoted",
    "Morning check of the build farm, the nightly jobs and the disk space",
    "Workspace switch costs too much main-thread time on the web",
    "Reconnect policy backoff with jitter so the fleet does not stampede",
    "Quarterly invoices, the overdue ones and the reminders to send")

  /** The conversations, each in a workspace or (every fifth) in every one (`workspace` -1). */
  val talks: Vector[Talk] = (0 until 58).toVector.map { i =>
    Talk("t" + i.toString, topics(i % topics.size) + " (" + (i + 1).toString + ")", personas(i % personas.size),
      "The last thing said in conversation " + (i + 1).toString + ": " + topics((i + 3) % topics.size).toLowerCase +
        ", and a few more words that run well past the row.", 1790000000000L - i.toLong * 3600000L,
      if (i % 4 == 0) i % 7 + 1 else 0, if (i % 5 == 0) -1 else i % count)
  }

  /** The conversations workspace `w` lists. */
  def talksOf(w: Int): Vector[Talk] = talks.filter(t => t.workspace < 0 || t.workspace == w)

  /** Workspace `w`'s tabs: five to eight. */
  def tabsOf(w: Int): Vector[String] = (1 to 5 + (w * 3) % 4).toVector.map(j => names(w) + " " + tabName(j))
  private def tabName(j: Int): String = Vector("README.md", "build.sbt", "Main.scala", "Session.scala",
    "Sidebar.scala", "notes about the reconnect policy.md", "WorkspaceSwitchCheck.scala", "CHANGELOG.md")(j - 1)

  /** Workspace `w`'s other files, as its IDE lists them: some two hundred, their names long. */
  def filesOf(w: Int): Vector[Entry] = (0 until 180 + w * 10).toVector.map(k => Entry("/" + names(w) + "/src/" + k.toString,
    "Source file " + k.toString + " of " + names(w) + " with a name long enough to be cut by its row.scala", folder = false))

  /** Workspace `w`'s folders, each with its children listed (path -> children), and which are open: none for the
    * third. */
  def foldersOf(w: Int): (Vector[Entry], Vector[(String, Vector[Entry])], Set[String]) =
    if (w == 2) (Vector.empty, Vector.empty, Set.empty)
    else {
      val roots = (0 until 4).toVector.map(f => Entry("/" + names(w) + "/folder-" + f.toString,
        names(w).toLowerCase + "-" + Vector("server", "client", "shared", "integration")(f), folder = true))
      val listed = roots.map { r =>
        r.path -> (0 until 8 + w * 2).toVector.map(k => Entry(r.path + "/" + k.toString,
          "a long file name number " + k.toString + " in " + r.name + " that the row cuts short.scala", folder = false))
      }
      (roots, listed, roots.take(3).map(_.path).toSet)
    }
}
