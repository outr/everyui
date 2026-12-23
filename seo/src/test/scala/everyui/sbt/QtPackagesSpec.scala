package everyui.sbt

import org.scalatest.matchers.should.Matchers
import org.scalatest.wordspec.AnyWordSpec

/** What EveryUIQtPlugin links a Qt app with (QtPackages): Qt 6's Widgets, Svg, Quick and Network and libcurl,
  * Multimedia only for players (and Qt PDF for its PDFs' library, which the program itself never links), WebEngine
  * (its widgets and its Quick) only for embeds, pkg-config's words, and the error naming each package it does not
  * find. */
class QtPackagesSpec extends AnyWordSpec with Matchers {
  // Qt D-Bus is linked on Linux alone (the screen reader's bus, e02d2900)
  private val dbus: Seq[String] =
    if (sys.props.getOrElse("os.name", "").toLowerCase.contains("linux")) Seq("Qt6DBus") else Nil
  private val qt: Seq[String] = Seq("Qt6Widgets", "Qt6Svg", "Qt6Quick", "Qt6Network") ++ dbus

  "The Qt backend's packages" should {
    "be Qt 6's Widgets, Svg and Quick, and libcurl, with Multimedia and PDF only for media and WebEngine for embeds" in {
      QtPackages.packages(web = false, media = false) shouldBe qt :+ "libcurl"
      QtPackages.packages(web = false, media = true) shouldBe qt ++ Seq("Qt6Multimedia", "Qt6Pdf", "libcurl")
      QtPackages.packages(web = true, media = false) shouldBe
        qt ++ Seq("Qt6WebEngineWidgets", "Qt6WebEngineQuick", "Qt6QuickWidgets", "libcurl")
      QtPackages.packages(web = true, media = true) shouldBe
        qt ++ Seq("Qt6Multimedia", "Qt6Pdf", "Qt6WebEngineWidgets", "Qt6WebEngineQuick", "Qt6QuickWidgets", "libcurl")
    }

    "read pkg-config's flags as their words" in {
      QtPackages.words("  -I/usr/include/qt6 -I/usr/include/qt6/QtWidgets\n-DQT_WIDGETS_LIB  \n") shouldBe
        Seq("-I/usr/include/qt6", "-I/usr/include/qt6/QtWidgets", "-DQT_WIDGETS_LIB")
      QtPackages.words("\n") shouldBe Nil
    }

    "name each package pkg-config does not find, and what to install" in {
      val found = Set("Qt6Widgets", "libcurl")
      QtPackages.missing(web = false, media = false, found) shouldBe Seq("Qt6Svg", "Qt6Quick", "Qt6Network") ++ dbus
      QtPackages.missing(web = true, media = true, found) shouldBe
        Seq("Qt6Svg", "Qt6Quick", "Qt6Network") ++ dbus ++
          Seq("Qt6Multimedia", "Qt6Pdf", "Qt6WebEngineWidgets", "Qt6WebEngineQuick", "Qt6QuickWidgets")
      QtPackages.missing(web = true, media = true, found ++ dbus ++ Set("Qt6Svg", "Qt6Quick", "Qt6Network",
        "Qt6Multimedia", "Qt6Pdf", "Qt6WebEngineWidgets", "Qt6WebEngineQuick", "Qt6QuickWidgets")) shouldBe Nil
      val said = QtPackages.problem(web = true, media = true, Seq("Qt6Svg", "Qt6WebEngineWidgets"))
      said should include("which finds no Qt6Svg, Qt6WebEngineWidgets:")
      said should include(
        "Qt 6.4 or later: base, Svg, Declarative (Quick), Multimedia, PDF (WebEngine's qtpdf), WebEngine, and libcurl")
      val tray = QtPackages.problem(web = false, media = false, Seq("libcurl"))
      tray should not include "WebEngine"
      tray should not include "Multimedia"
    }
    "link no Qt PDF into the program, whose own library links it" in {
      QtPackages.linked(web = true, media = true) shouldBe
        qt ++ Seq("Qt6Multimedia", "Qt6WebEngineWidgets", "Qt6WebEngineQuick", "Qt6QuickWidgets", "libcurl")
      QtPdfLibrary.module.packages shouldBe Seq("Qt6Widgets", "Qt6Pdf")
    }

    "run pkg-config as the build says, a container's where its compiler is one" in {
      // echo stands in for a command that runs the container's pkg-config: what it is given is what it would be asked
      QtPackages.flags("--cflags", web = false, media = true, pkgConfig = Seq("echo", "in-container")) shouldBe
        Seq("in-container", "--cflags") ++ qt ++ Seq("Qt6Multimedia", "libcurl")
      QtPackages.exists("Qt6Widgets", pkgConfig = Seq("true")) shouldBe true
      QtPackages.exists("Qt6Widgets", pkgConfig = Seq("false")) shouldBe false
      QtPackages.pkgConfig shouldBe Seq("pkg-config")
    }
  }
}
