package everyui.qt

import scala.scalanative.reflect.annotation.EnableReflectiveInstantiation

/** What an optional module's class is (the web guests, the players), so that `Os.made` finds it by its name where the
  * build has it: on Scala Native, made reflectively instantiable. */
@EnableReflectiveInstantiation
trait Instantiable
