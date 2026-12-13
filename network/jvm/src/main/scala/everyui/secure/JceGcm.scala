package everyui.secure

import javax.crypto.Cipher
import javax.crypto.spec.{GCMParameterSpec, SecretKeySpec}

/** AES-GCM with a 256-bit key and a 128-bit tag, by the JDK's own cipher: `seal` answers the nonce, the ciphertext and
  * the tag in one array; `open` takes that back to the plaintext, throwing (AEADBadTagException) where the tag does not
  * match. */
object JceGcm {
  def seal(key: Array[Byte], nonce: Array[Byte], plaintext: Array[Byte]): Array[Byte] = {
    val cipher = Cipher.getInstance("AES/GCM/NoPadding")
    cipher.init(Cipher.ENCRYPT_MODE, new SecretKeySpec(key, "AES"), new GCMParameterSpec(128, nonce))
    val out = new Array[Byte](nonce.length + plaintext.length + 16)
    System.arraycopy(nonce, 0, out, 0, nonce.length)
    cipher.doFinal(plaintext, 0, plaintext.length, out, nonce.length)
    out
  }

  def open(key: Array[Byte], box: Array[Byte]): Array[Byte] = {
    val cipher = Cipher.getInstance("AES/GCM/NoPadding")
    cipher.init(Cipher.DECRYPT_MODE, new SecretKeySpec(key, "AES"), new GCMParameterSpec(128, box, 0, 12))
    cipher.doFinal(box, 12, box.length - 12)
  }
}
