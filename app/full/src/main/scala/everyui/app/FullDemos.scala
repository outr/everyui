package everyui.app

/** The demos of what only the web, the desktop and Android run (lists, pickers, voice, the platform's services), which the Roku and tvOS are not
  * compiled with (`app/native` has the Roku's `FullDemos`, which runs none, and `app/apple` tvOS's, which runs its few). */
object FullDemos {
  /** Run the demo named `demo`, if it is one of these. Whether it was. */
  def run(demo: String): Boolean =
    if (demo == "hops") {
      HopsDemo.run()
      true
    }
    else if (demo == "treebadge") {
      TreeBadgeDemo.run()
      true
    }
    else if (demo == "rowtips") {
      RowTipsDemo.run()
      true
    }
    else if (demo == "richtips") {
      RichTipsDemo.run()
      true
    }
    else if (demo == "picker") {
      PickerDemo.run()
      true
    }
    else if (demo == "voice") {
      VoiceDemo.run()
      true
    }
    else if (demo == "pagedtable") {
      PagedTableDemo.run()
      true
    }
    else if (demo == "zoom") {
      ZoomDemo.run()
      true
    }
    else if (demo == "map") {
      MapDemo.run()
      true
    }
    else if (demo == "graph") {
      GraphDemo.run()
      true
    }
    else if (demo == "forcegraph") {
      ForceGraphDemo.run()
      true
    }
    else if (demo == "platform") {
      PlatformDemo.run()
      true
    }
    else if (demo == "video") {
      VideoDemo.run()
      true
    }
    else if (demo == "centermix") {
      CenterMixDemo.run()
      true
    }
    else if (demo == "listening") {
      ListeningDemo.run()
      true
    }
    else if (demo == "transfer") {
      TransferDemo.run()
      true
    }
    else if (demo == "capture") {
      CaptureDemo.run()
      true
    }
    else if (demo == "datatable") {
      DataTableDemo.run()
      true
    }
    else if (demo == "wrap") {
      WrapDemo.run()
      true
    }
    else if (demo == "effects") {
      EffectsDemo.run()
      true
    }
    else if (demo == "quota") {
      QuotaDemo.run()
      true
    }
    else if (demo == "bars") {
      ScrollBarsDemo.run()
      true
    }
    else if (demo == "rail") {
      RailDemo.run()
      true
    }
    else if (demo == "feel") {
      ScrollFeelDemo.run()
      true
    }
    else if (demo == "turns") {
      TurnHeaderDemo.run()
      true
    }
    else if (demo == "press") {
      PressDemo.run()
      true
    }
    else if (demo == "webboard") {
      WebBoardDemo.run()
      true
    }
    else if (demo == "prejoin") {
      PreJoinDemo.run()
      true
    }
    else if (demo == "filedrop") {
      FileDropDemo.run()
      true
    }
    else if (demo == "bell") {
      BellDemo.run()
      true
    }
    else if (demo == "agent") {
      AgentDemo.run()
      true
    }
    else if (demo == "background" || everyui.render.Platform.path().startsWith("/background")) {
      // what runs with the app closed (ExampleBackground); its notice's Open opens the app at /background/opened
      BackgroundDemo.run()
      true
    }
    else if (demo == "notices" || everyui.render.Platform.path().startsWith("/notices")) {
      // the app's own notices with an importance and buttons (Notice.importance, Notice.actions)
      NoticesDemo.run()
      true
    }
    else if (demo == "bounce") {
      // videos taken out of their rows and put back just after they began, none of them black
      BounceDemo.run()
      true
    }
    else if (demo == "pinned") {
      // a server held to a key it was given (Network.origins): a call, a picture and a video from it
      PinnedDemo.run()
      true
    }
    else if (demo == "pagescale") {
      // a page of the web at the size the app is drawn at (UiScale), which says how wide it is laid out
      PageScaleDemo.run()
      true
    }
    else if (demo == "moving") {
      // GIFs that play, stop and start (ImageView.playing, moves), made by SampleGif
      MovingDemo.run()
      true
    }
    else if (demo == "selfupdate" || everyui.render.Platform.path().startsWith("/selfupdate")) {
      // the example updating itself (SelfUpdate); its "Update ready" notice opens the app at /selfupdate/install
      SelfUpdateDemo.run()
      true
    }
    else if (demo == "launcher" || everyui.render.Platform.path().startsWith("/launcher")) {
      // shortcuts on the launcher and a quick settings tile (LauncherShortcuts, Tiles), which open the app at /launcher/<id>
      LauncherDemo.run()
      true
    }
    else if (demo == "inbox" || everyui.render.Platform.path().startsWith("/inbox")) {
      // the home-screen widget's taps open the app at /inbox (InboxWidgets)
      InboxDemo.run()
      true
    }
    else false
}
