package everyui.render

import everyui.audio.{CaptureEnd, PcmOutput}
import org.scalajs.dom

import scala.scalajs.js
import scala.scalajs.js.typedarray.Float32Array

/** Voice audio (`everyui.audio`) through Web Audio: one AudioContext for the page, the microphone from `getUserMedia`
  * read by an AudioWorklet, and players as buffers scheduled on the context's clock ([[WebAudioOutput]]).
  *
  * The worklet is a file of the bundle's, `everyui-audio/capture.js` (in everyui-web's resources, which sbt-everyui's
  * `everyuiWebGuests` copies beside the page), so a page whose policy takes scripts from its own origin alone
  * (`script-src 'self'`, `BundlePolicy.page`'s as well as the strict one's) lets it load: a worklet's module is a script
  * to that policy, which refuses it from a `blob:` whatever `worker-src` says. (0.1.107) It hands the microphone's
  * samples (the channels mixed down) to the page in blocks of 1024 at the context's rate, and the shared layer resamples
  * them. A browser without AudioWorklet, and one where the worklet does not load (its file not served, refused by a
  * policy or a proxy, not answered in five seconds), records with a ScriptProcessor in the same capture instead.
  *
  * A browser keeps a page silent until the person has touched it: the context is resumed on the first pointer or key
  * after it is made, and again on each start of a capture or a chunk played, which a tap lets through. */
object AudioAccess {
  // the capture worklet's file, everyui-audio/capture.js (in the resources), as it is, for a page not served over HTTP
  // (a TV's package, from file:), which loads no module from a file: a change here is made there too (WebAudioFileSpec)
  private val processor: String =
    """class EveryUICapture extends AudioWorkletProcessor {
      |  constructor() {
      |    super();
      |    this.block = new Float32Array(1024);
      |    this.n = 0;
      |    this.live = true;
      |    this.port.onmessage = () => { this.live = false; };
      |  }
      |  process(inputs) {
      |    const input = inputs[0];
      |    if (input && input.length > 0) {
      |      const channels = input.length, frames = input[0].length;
      |      for (let i = 0; i < frames; i++) {
      |        let v = 0;
      |        for (let c = 0; c < channels; c++) v += input[c][i];
      |        this.block[this.n++] = v / channels;
      |        if (this.n === this.block.length) {
      |          this.port.postMessage(this.block, [this.block.buffer]);
      |          this.block = new Float32Array(1024);
      |          this.n = 0;
      |        }
      |      }
      |    }
      |    return this.live;
      |  }
      |}
      |registerProcessor('everyui-capture', EveryUICapture);
      |""".stripMargin

  private var shared: Option[js.Dynamic] = None
  private var worklet: Option[js.Promise[Any]] = None
  // whether a capture has given up waiting for the worklet, which has neither loaded nor failed since
  private var stalled: Boolean = false
  // how long a capture waits for the worklet before it goes on without, in milliseconds
  private val patience: Double = 5000.0

  private def audioContextClass: js.Dynamic = {
    val w = dom.window.asInstanceOf[js.Dynamic]
    if (!js.isUndefined(w.AudioContext)) w.AudioContext else w.webkitAudioContext
  }

  /** The page's AudioContext, made on first use. */
  def context(): js.Dynamic = shared.getOrElse {
    val ctx = js.Dynamic.newInstance(audioContextClass)(js.Dynamic.literal(latencyHint = "interactive"))
    shared = Some(ctx)
    val wake: js.Function1[dom.Event, Unit] = (_: dom.Event) => resume()
    List("pointerdown", "keydown", "touchend").foreach(e => dom.document.addEventListener(e, wake, true))
    ctx
  }

  /** The context let run, where the page may make sound yet. */
  def resume(): Unit = shared.foreach { ctx =>
    if (ctx.state.asInstanceOf[String] == "suspended")
      ctx.resume().asInstanceOf[js.Promise[Any]].`catch`[Any]((_: Any) => ())
  }

  def capturable(): Boolean = {
    val nav = dom.window.navigator.asInstanceOf[js.Dynamic]
    !js.isUndefined(audioContextClass) && !js.isUndefined(nav.mediaDevices) &&
      !js.isUndefined(nav.mediaDevices.getUserMedia)
  }

  def playable(): Boolean = !js.isUndefined(audioContextClass)

  /** Whether the browser takes `getUserMedia`'s echoCancellation. */
  def cancelsEcho(): Boolean = capturable() && {
    val devices = dom.window.navigator.asInstanceOf[js.Dynamic].mediaDevices
    !js.isUndefined(devices.getSupportedConstraints) &&
      said(devices.getSupportedConstraints().echoCancellation)
  }
  // a flag of the browser's, true only where it says so
  private def said(flag: js.Dynamic): Boolean = !js.isUndefined(flag) && flag.asInstanceOf[Any] == true

  def capture(rate: Int, echoCancellation: Boolean, desktopCanceller: Boolean, opened: (Int, Boolean) => Unit,
              heard: Array[Float] => Unit, ended: CaptureEnd => Unit): () => Unit = {
    var stopped = false
    var release: () => Unit = () => ()
    if (!capturable()) ended(CaptureEnd.Unavailable)
    else {
      val ctx = context()
      resume()
      val constraints = js.Dynamic.literal(audio = js.Dynamic.literal(
        echoCancellation = echoCancellation, noiseSuppression = echoCancellation, autoGainControl = echoCancellation,
        channelCount = 1))
      val asked = dom.window.navigator.asInstanceOf[js.Dynamic].mediaDevices.getUserMedia(constraints)
        .asInstanceOf[js.Promise[js.Dynamic]]
      asked.`then`[Unit]((stream: js.Dynamic) => {
        val tracks = stream.getTracks().asInstanceOf[js.Array[js.Dynamic]]
        // what this capture holds, each let go once, however it ends: the page's context stays, which players share
        var held: List[() => Unit] = List(() => tracks.foreach(t => t.stop()))
        release = () => {
          val all = held
          held = Nil
          all.foreach(f => try f() catch { case _: Throwable => () })
        }
        def hold(f: () => Unit): Unit = held = f :: held
        def failed(why: Any): Unit = if (!stopped) {
          stopped = true
          release()
          ended(CaptureEnd.broke(String.valueOf(why)))
        }
        if (stopped) release()
        else try {
          tracks.foreach(t => t.onended = (() => if (!stopped) {
            stopped = true
            release()
            ended(CaptureEnd.Lost)
          }): js.Function0[Unit])
          val source = ctx.createMediaStreamSource(stream)
          hold(() => source.disconnect())
          // a node that is never heard: what keeps the graph pulling the microphone through in every browser
          val silent = ctx.createGain()
          silent.gain.value = 0
          silent.connect(ctx.destination)
          hold(() => silent.disconnect())
          // (what the browser says it did, which may be less than it was asked)
          val cancelling = tracks.headOption.exists(t => !js.isUndefined(t.getSettings) && said(t.getSettings().echoCancellation))
          val block: js.Function1[Float32Array, Unit] = (data: Float32Array) =>
            if (!stopped) heard(Array.tabulate(data.length)(i => data(i)))
          def connect(node: js.Dynamic): Unit = {
            hold(() => node.disconnect())
            source.connect(node)
            node.connect(silent)
            opened(ctx.sampleRate.asInstanceOf[Double].toInt, cancelling)
          }
          // the one that records, the worklet or the ScriptProcessor, is chosen once: whichever comes after is not made
          var chosen = false
          def process(): Unit = if (!stopped && !chosen) {
            chosen = true
            try {
              val node = ctx.createScriptProcessor(2048, 1, 1)
              node.onaudioprocess = ((e: js.Dynamic) =>
                block(e.inputBuffer.getChannelData(0).asInstanceOf[Float32Array])): js.Function1[js.Dynamic, Unit]
              hold(() => node.onaudioprocess = null)
              connect(node)
            } catch { case t: Throwable => failed(t) }
          }
          def without(why: String): Unit = if (!stopped && !chosen) {
            Platform.log("[microphone] recording without the capture worklet: " + why)
            process()
          }
          if (js.isUndefined(ctx.audioWorklet)) process()
          else if (stalled) without("it has still not loaded")
          else {
            val waiting = dom.window.setTimeout(() => {
              if (!stopped && !chosen) stalled = true
              without("it has not loaded in " + (patience / 1000).toInt.toString + " s")
            }, patience)
            hold(() => dom.window.clearTimeout(waiting))
            loadWorklet(ctx).`then`[Unit]((_: Any) => {
              dom.window.clearTimeout(waiting)
              if (!stopped && !chosen) {
                // (a file answered with something else loads and registers nothing: making the node then throws)
                val made: Either[String, js.Dynamic] =
                  try Right(js.Dynamic.newInstance(dom.window.asInstanceOf[js.Dynamic].AudioWorkletNode)(ctx, "everyui-capture",
                    js.Dynamic.literal(numberOfInputs = 1, numberOfOutputs = 1, outputChannelCount = js.Array(1))))
                  catch { case t: Throwable => Left(String.valueOf(t)) }
                made match {
                  case Left(why) => without(why)
                  case Right(node) =>
                    chosen = true
                    try {
                      node.port.onmessage = ((e: js.Dynamic) => block(e.data.asInstanceOf[Float32Array])): js.Function1[js.Dynamic, Unit]
                      // (told to end, or the browser runs it for as long as the page's context lives)
                      hold(() => {
                        node.port.onmessage = null
                        node.port.postMessage("stop")
                      })
                      connect(node)
                    } catch { case t: Throwable => failed(t) }
                }
              }
            }, js.defined((e: Any) => {
              dom.window.clearTimeout(waiting)
              without(String.valueOf(e))
            }))
          }
        } catch { case t: Throwable => failed(t) }
      }, js.defined((e: Any) => if (!stopped) {
        stopped = true
        val name = String.valueOf(e.asInstanceOf[js.Dynamic].name)
        ended(
          if (name == "NotAllowedError" || name == "SecurityError") CaptureEnd.Denied
          else if (name == "NotFoundError" || name == "OverconstrainedError" || name == "NotReadableError") CaptureEnd.Unavailable
          else CaptureEnd.broke(String.valueOf(e)))
      }))
    }
    () => if (!stopped) {
      stopped = true
      release()
    }
  }

  /** Where the capture worklet's file is (`everyui-audio/capture.js`, everyui-web's, which sbt-everyui's
    * `everyuiWebGuests` copies beside the page): relative to the page's base, or a whole address. A sealed bundle's is
    * found under its own base (`WebAssets`). (0.1.97; for every page 0.1.107) */
  var workletRoot: String = "everyui-audio"

  /** The capture worklet, added to the context once, or again by the next capture where it failed: from its file
    * (`workletRoot`), which a page's policy lets load. A page not served over HTTP (a TV's package) loads no module from
    * a file, so it is a blob of `processor` there, and the file where that is refused. */
  private def loadWorklet(ctx: js.Dynamic): js.Promise[Any] = worklet.getOrElse {
    def file(): js.Promise[Any] =
      try ctx.audioWorklet.addModule(TrustedTypes.scriptUrl(PageScript.file(workletRoot, "capture.js"))).asInstanceOf[js.Promise[Any]]
      catch { case t: Throwable => js.Promise.reject(t.getMessage).asInstanceOf[js.Promise[Any]] }
    def blob(): js.Promise[Any] =
      try {
        val text = new dom.Blob(js.Array(processor), new dom.BlobPropertyBag { `type` = "application/javascript" })
        ctx.audioWorklet.addModule(dom.URL.createObjectURL(text)).asInstanceOf[js.Promise[Any]]
      } catch { case t: Throwable => js.Promise.reject(t.getMessage).asInstanceOf[js.Promise[Any]] }
    val served = dom.window.location.protocol.startsWith("http")
    val loading: js.Promise[Any] = if (served || StrictPage.on) file() else blob().`catch`[Any]((_: Any) => file())
    worklet = Some(loading)
    loading.`then`[Unit]((_: Any) => stalled = false, js.defined((_: Any) => {
      stalled = false
      worklet = None
    }))
    loading
  }

  def output(sampleRate: Int, drained: Long => Unit): PcmOutput = new WebAudioOutput(sampleRate, drained)
}
