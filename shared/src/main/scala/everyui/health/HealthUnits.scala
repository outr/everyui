package everyui.health

/** The conversions a health record's units are shown in, the records themselves keeping one unit a measure: blood
  * glucose between mmol/L and mg/dL (18 mg/dL to 1 mmol/L, glucose's molar mass as Health Connect rounds it), Celsius
  * and Fahrenheit, kilograms and pounds, and a fraction (a store that keeps oxygen saturation as 0 to 1) as percent. */
object HealthUnits {
  /** mg/dL in 1 mmol/L of glucose. */
  val glucoseFactor: Double = 18.0

  def mgPerDecilitre(mmolPerLitre: Double): Double = mmolPerLitre * glucoseFactor

  def mmolPerLitre(mgPerDecilitre: Double): Double = mgPerDecilitre / glucoseFactor

  def fahrenheit(celsius: Double): Double = celsius * 9.0 / 5.0 + 32.0

  def celsius(fahrenheit: Double): Double = (fahrenheit - 32.0) * 5.0 / 9.0

  def pounds(kilograms: Double): Double = kilograms / 0.45359237

  def kilograms(pounds: Double): Double = pounds * 0.45359237

  def percent(fraction: Double): Double = fraction * 100.0
}
