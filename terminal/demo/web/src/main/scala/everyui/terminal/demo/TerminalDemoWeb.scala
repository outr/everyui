package everyui.terminal.demo

import scala.scalajs.js

/** The demo in a web page (terminal/demo/web/index.html): `sbt terminalDemo/demoBundle`. With `?check=ground` the page
  * runs TerminalGroundCheck's terminal instead (webcheck's TerminalGroundCheck). */
object TerminalDemoWeb {
  def main(args: Array[String]): Unit = {
    val query = js.Dynamic.global.location.search.asInstanceOf[String]
    if (query.contains("check=ground")) TerminalGroundCheck.run() else TerminalDemo.run()
  }
}
