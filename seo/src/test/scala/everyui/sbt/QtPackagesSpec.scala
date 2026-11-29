package everyui.sbt

import org.scalatest.matchers.should.Matchers
import org.scalatest.wordspec.AnyWordSpec

/** What EveryUIQtPlugin links a Qt app with (QtPackages): Qt 6's packages and libcurl, WebEngine only for embeds,
  * pkg-config's words, and the error naming each package it does not find. */
class QtPackagesSpec extends AnyWordSpec with Matchers {
  "The Qt backend's packages" should {
    "be Qt 6's Widgets, D-Bus, Multimedia and Svg, and libcurl, without WebEngine unless for embeds" in {
      QtPackages.packages(web = false) shouldBe Seq("Qt6Widgets", "Qt6DBus", "Qt6Multimedia", "Qt6Svg", "libcurl")
      QtPackages.packages(web = true) shouldBe
        Seq("Qt6Widgets", "Qt6DBus", "Qt6Multimedia", "Qt6Svg", "Qt6WebEngineWidgets", "libcurl")
    }

    "read pkg-config's flags as their words" in {
      QtPackages.words("  -I/usr/include/qt6 -I/usr/include/qt6/QtWidgets\n-DQT_WIDGETS_LIB  \n") shouldBe
        Seq("-I/usr/include/qt6", "-I/usr/include/qt6/QtWidgets", "-DQT_WIDGETS_LIB")
      QtPackages.words("\n") shouldBe Nil
    }

    "name each package pkg-config does not find, and what to install" in {
      val found = Set("Qt6Widgets", "Qt6DBus", "Qt6Multimedia", "libcurl")
      QtPackages.missing(web = false, found) shouldBe Seq("Qt6Svg")
      QtPackages.missing(web = true, found) shouldBe Seq("Qt6Svg", "Qt6WebEngineWidgets")
      QtPackages.missing(web = true, found ++ Set("Qt6Svg", "Qt6WebEngineWidgets")) shouldBe Nil
      val said = QtPackages.problem(web = true, Seq("Qt6Svg", "Qt6WebEngineWidgets"))
      said should include("which finds no Qt6Svg, Qt6WebEngineWidgets:")
      said should include("WebEngine, and libcurl")
      QtPackages.problem(web = false, Seq("libcurl")) should not include "WebEngine"
    }
  }
}
