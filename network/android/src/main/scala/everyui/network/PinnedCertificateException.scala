package everyui.network

/** A server's certificate whose key is not among those its origin is held to (`PinnedTrust`). */
class PinnedCertificateException
  extends java.security.cert.CertificateException("the certificate does not hold a pinned key")
