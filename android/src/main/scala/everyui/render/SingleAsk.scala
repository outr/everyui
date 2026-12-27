package everyui.render

import okhttp3.{Interceptor, OkHttpClient, Response}

/** A server's word to ask again at once (a 503 with `Retry-After: 0`) kept from OkHttp, which heeds it whatever its
  * client says of retries, for a source each of whose requests is made once (`MediaSupport.retries`). */
class SingleAsk extends Interceptor {
  override def intercept(chain: Interceptor.Chain): Response = {
    val answer = chain.proceed(chain.request())
    if (answer.code() == 503) answer.newBuilder().removeHeader("Retry-After").build() else answer
  }
}

object SingleAsk {
  /** `client` made to send each request once: on no second connection, and not again as the server asks. */
  def on(client: OkHttpClient.Builder): OkHttpClient.Builder =
    client.retryOnConnectionFailure(false).addNetworkInterceptor(new SingleAsk)
}
