package everyui.qt

import java.io.File
import java.util.concurrent.TimeUnit

/** A Wayland desktop's screen sharing, of a spec's own and nothing of the person's: a D-Bus of its own (a config that
  * starts no service); a PipeWire of its own (its socket in `dir`, no session manager, no device), its one video
  * source GStreamer's SMPTE bars, offered as a screen's stream is (BGRx); and on that bus a fake desktop portal's
  * ScreenCast (everyui-fake-screencast.c, built here with cc and libsystemd), which hands out that source with no
  * dialog. What a session manager would do, linking the source to whoever asks for it, a loop of pw-link's does.
  *
  * All of it is one shell's (`ScreenCastStage.script`, its children ended with it): a spec on Scala Native waits for
  * its app beside it, and a wait there can be handed another child's end, so the spec starts one process here, not
  * seven, and reads what it says in its log. `env` is what the app is given: the bus, and a Wayland session as Chromium
  * looks for one (it then shares through the portal; the app itself stays on its X display). `available` where all of
  * it could be had (dbus-daemon, pipewire, pw-cli, pw-link, gst-launch-1.0 with PipeWire's plugin, cc and libsystemd). */
class ScreenCastStage(dir: File) {
  private val bus = new File(dir, "bus")
  private val log = new File(dir, "stage.log")
  private val portalLog = new File(dir, "portal.log")
  private var shell: Option[Process] = None

  private def read(f: File): String = if (f.isFile) new String(java.nio.file.Files.readAllBytes(f.toPath), "UTF-8") else ""

  /** Whether it all runs: the bus, PipeWire with its source, and the portal on the bus. */
  val available: Boolean = {
    dir.mkdirs()
    java.nio.file.Files.setPosixFilePermissions(dir.toPath, java.nio.file.attribute.PosixFilePermissions.fromString("rwx------"))
    val source = Seq("qt/src/test/resources", "src/test/resources", "../qt/src/test/resources")
      .map(d => new File(d, "everyui-fake-screencast.c")).find(_.isFile)
    source.nonEmpty && {
      val script = new File(dir, "stage.sh")
      java.nio.file.Files.write(script.toPath, ScreenCastStage.script.getBytes("UTF-8"))
      java.nio.file.Files.write(new File(dir, "bus.conf").toPath,
        ScreenCastStage.busConfig(bus.getAbsolutePath).getBytes("UTF-8"))
      java.nio.file.Files.write(new File(dir, "pipewire.conf").toPath, ScreenCastStage.pipewireConfig.getBytes("UTF-8"))
      val pb = new ProcessBuilder("bash", script.getAbsolutePath, dir.getAbsolutePath, source.get.getAbsolutePath)
      pb.environment().clear()
      pb.environment().put("PATH", "/usr/bin:/bin")
      pb.environment().put("HOME", dir.getAbsolutePath)
      pb.redirectErrorStream(true).redirectOutput(log)
      shell = Some(pb.start())
      val end = System.nanoTime() + 120000000000L
      while (!read(log).contains("stage ") && System.nanoTime() < end) Thread.sleep(100)
      read(log).contains("stage ready")
    }
  }

  /** What the portal said it was asked, a line each ("portal CreateSession"). */
  def said: String = read(portalLog)

  /** The app's environment besides QtOnDisplay's: this bus, and a Wayland session as Chromium tells one. */
  def env: Map[String, String] = Map("DBUS_SESSION_BUS_ADDRESS" -> ("unix:path=" + bus.getAbsolutePath),
    "XDG_SESSION_TYPE" -> "wayland", "WAYLAND_DISPLAY" -> "everyui-spec-no-wayland")

  /** All of it ended: the shell told, and it ends what it started. */
  def stop(): Unit = shell.foreach { p =>
    p.destroy()
    p.waitFor(20L, TimeUnit.SECONDS)
  }
}

object ScreenCastStage {
  /** The stage, as a shell runs it (`bash stage.sh <dir> <the portal's source>`): the portal built, the bus, PipeWire,
    * the pattern, the portal handed the pattern's node, and the links made, twice a second, from the pattern to every
    * input not linked (by the ports' ids: a stream made again takes the name of one let go). It says "stage ready" once
    * the portal runs, else "stage unavailable: <why>", and ends everything it started as it is ended (PipeWire killed:
    * it asserts as it is asked to end, and would leave a core). */
  val script: String =
    """dir=$1; source=$2
      |cd "$dir"
      |trap 'kill $(jobs -p) 2>/dev/null; kill -9 $pw 2>/dev/null; exit 0' TERM INT EXIT
      |fail() { echo "stage unavailable: $1"; exit 1; }
      |cc -O1 -o everyui-fake-screencast "$source" $(pkg-config --cflags --libs libsystemd) > cc.log 2>&1 || fail "the portal did not build"
      |dbus-daemon --config-file="$dir/bus.conf" --nofork --nopidfile > bus.log 2>&1 &
      |PIPEWIRE_RUNTIME_DIR="$dir" XDG_RUNTIME_DIR="$dir" DBUS_SESSION_BUS_ADDRESS="unix:path=$dir/bus" \
      |  pipewire -c "$dir/pipewire.conf" > pipewire.log 2>&1 &
      |pw=$!
      |export PIPEWIRE_REMOTE="$dir/pipewire-0"
      |for i in $(seq 50); do [ -S "$dir/bus" ] && [ -S "$dir/pipewire-0" ] && break; sleep 0.1; done
      |[ -S "$dir/pipewire-0" ] || fail "no PipeWire"
      |gst-launch-1.0 -q videotestsrc pattern=smpte is-live=true ! video/x-raw,format=BGRx,width=640,height=480,framerate=30/1 \
      |  ! pipewiresink mode=provide client-name=everyui-spec-screen \
      |  "stream-properties=props,media.class=Video/Source,node.name=everyui-spec-screen" > source.log 2>&1 &
      |# (GStreamer scans its plugins first, in a HOME of its own: a while under load)
      |for i in $(seq 300); do
      |  node=$(pw-cli ls Node | awk '/^[[:space:]]*id /{gsub(",","",$2); id=$2} /"everyui-spec-screen"/{print id; exit}')
      |  [ -n "$node" ] && break; sleep 0.2
      |done
      |[ -n "$node" ] || fail "no test pattern"
      |./everyui-fake-screencast "unix:path=$dir/bus" "$node" "$dir/pipewire-0" > portal.log 2>&1 &
      |for i in $(seq 50); do grep -q "portal ready" portal.log && break; sleep 0.1; done
      |grep -q "portal ready" portal.log || fail "no portal"
      |echo "stage ready: node $node"
      |while true; do
      |  out=$(pw-link -oI | awk '/everyui-spec-screen:/{print $1; exit}')
      |  links=$(pw-link -lI)
      |  if [ -n "$out" ]; then
      |    pw-link -iI | while read -r id name; do
      |      echo "$links" | grep -q "^ *$id " || { pw-link "$out" "$id" 2>/dev/null && echo "linked $id $name"; }
      |    done
      |  fi
      |  sleep 0.5
      |done
      |""".stripMargin

  /** A session bus that starts no service (no service directory), anyone on it owning and calling anything. */
  def busConfig(socket: String): String =
    s"""<!DOCTYPE busconfig PUBLIC "-//freedesktop//DTD D-Bus Bus Configuration 1.0//EN"
       | "http://www.freedesktop.org/standards/dbus/1.0/busconfig.dtd">
       |<busconfig>
       |  <type>session</type>
       |  <listen>unix:path=$socket</listen>
       |  <auth>EXTERNAL</auth>
       |  <policy context="default">
       |    <allow send_destination="*" eavesdrop="true"/>
       |    <allow eavesdrop="true"/>
       |    <allow own="*"/>
       |  </policy>
       |</busconfig>
       |""".stripMargin

  /** A PipeWire of a spec's own: no device, no D-Bus, no session manager, no node until a client makes one. */
  val pipewireConfig: String =
    """context.properties = {
      |  core.daemon = true
      |  core.name = pipewire-0
      |  support.dbus = false
      |  mem.allow-mlock = false
      |}
      |context.spa-libs = {
      |  support.* = support/libspa-support
      |}
      |context.modules = [
      |  { name = libpipewire-module-protocol-native }
      |  { name = libpipewire-module-client-node }
      |  { name = libpipewire-module-access args = { } }
      |  { name = libpipewire-module-adapter }
      |  { name = libpipewire-module-link-factory }
      |  { name = libpipewire-module-metadata }
      |  { name = libpipewire-module-spa-node-factory }
      |]
      |""".stripMargin
}
