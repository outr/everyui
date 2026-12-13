package everyui.secure

/** A spec's key store: the keys in a map, reachable or not as the spec says, counting what is asked of it. */
final class MemoryKeys(kindHere: SecureKeyKind = SecureKeyKind.Os) extends SecureKeyHolder {
  @volatile var reachable: Boolean = true
  @volatile var loads: Int = 0
  private var held: Map[String, Array[Byte]] = Map.empty

  def kind: SecureKeyKind = kindHere
  def available: Boolean = reachable
  def load(name: String): Option[Array[Byte]] = synchronized {
    loads += 1
    held.get(name).map(_.clone())
  }
  def save(name: String, key: Array[Byte]): Unit = synchronized { held = held + (name -> key.clone()) }
  def delete(name: String): Unit = synchronized { held = held - name }
  def names: Set[String] = synchronized { held.keySet }
}
