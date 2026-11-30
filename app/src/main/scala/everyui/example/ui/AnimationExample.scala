package everyui.example.ui

import everyui.async.Task
import everyui._
import everyui.component.types.{PositionType, WhiteSpace}
import everyui.component.{ImageView, TextView}
import everyui.easing.Easing
import everyui.example.ExampleApp
import everyui.example.screen.UIExampleScreen
import everyui.font.GoogleFont
import everyui.image.Image
import everyui.render.Platform
import everyui.task._
import reactify._
import everyui.net._

import scala.concurrent.duration._

class AnimationExample extends UIExampleScreen {
  override def title: String = "Animation Example"
  override def path: URLPath = path"/examples/animation.html"

  override def createUI(): Task[Unit] = {
    Image("/images/icon.png").flatMap { img =>
      scribe.info(s"Image loaded! ${img.size}")
      GoogleFont.`Open Sans`.`regular`.load().map { fnt =>
        scribe.info(s"Font loaded! ${fnt.name}")
        var shift = 0.0
        Easing.map.toList.sortBy(_._1).foreach {
          case (name, easingFunction) => {
            val label = new TextView {
              content @= s"$name Example"
              font.size @= 24.0
              font.weight @= fnt
              position.`type` @= PositionType.Absolute
              position.top @= shift
              position.left @= 50.0
              color := ExampleApp.textColor
              whiteSpace @= WhiteSpace.NoWrap

              shift += 25.0
            }

            looped(
              sequential(
                label.position.right.to(container.size.width - 50.0).in(5.seconds).easing(easingFunction),
                sleep(2.seconds),
                label.position.left `to` 50.0 `in` 5.seconds `easing` easingFunction
              ),
              between = sleep(2.seconds)
            ).start(this)

            container.children += label
          }
        }

        val imageView = new ImageView {
          image @= img
          position.`type` @= PositionType.Absolute
          position.left @= 0.0
          position.middle := container.size.middle
        }

        container.children += imageView

        looped(
          parallel(
            sequential(
              synchronous(imageView.rotation @= 0.0),
              imageView.rotation `to` 6.0 `in` 20.seconds
            ),
            sequential(
              imageView.position.right `to` ui.size.width `in` 5.seconds `easing` Easing.bounceOut,
              imageView.position.bottom `to` container.size.height `in` 5.seconds `easing` Easing.bounceOut,
              imageView.position.left `to` 0.0 `in` 5.seconds `easing` Easing.bounceOut,
              imageView.position.top `to` 0.0 `in` 5.seconds `easing` Easing.bounceOut
            )
          )
        ).start(this)
      }
    }
  }

  /** youi's example animates for ever; here each animation runs once and rests, so the screen left showing asks for no
    * frames (`everyui.task.Frames`). Measuring the frame rate (`fps=1`, as the live checks launch it) keeps them going,
    * `between` each time round, so the rate measured is one of motion and two screenshots a second apart differ. */
  private def looped(moves: Animation, between: Animation = sequential()): Animation =
    if (Platform.launchArg("fps") == "1") forever(sequential(moves, between)) else moves
}
