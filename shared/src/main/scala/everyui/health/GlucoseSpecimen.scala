package everyui.health

/** What a blood glucose was measured in: a continuous monitor's interstitial fluid, a finger prick's capillary
  * blood, a laboratory's plasma or serum, tears, or whole blood. */
enum GlucoseSpecimen {
  case Unknown, InterstitialFluid, CapillaryBlood, Plasma, Serum, Tears, WholeBlood
}
