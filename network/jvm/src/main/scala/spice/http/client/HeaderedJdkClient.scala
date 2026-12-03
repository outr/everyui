package spice.http.client

import java.net.http as jvm
import java.net.{Authenticator, CookieHandler, ProxySelector}
import java.time.Duration
import java.util.Optional
import java.util.concurrent.{CompletableFuture, Executor}
import javax.net.ssl.{SSLContext, SSLParameters}

/** The JDK's client `jdk` as it is, but for its sockets, which open with `headers` as they are then: EveryUI's (its
  * User-Agent), which spice's JVM socket does not pass on (`JVMHttpClientInstance.webSocket` drops the headers it is
  * given, as of spice 1.10.21). Every call goes to `jdk` itself, its connections and threads shared. */
final class HeaderedJdkClient(jdk: jvm.HttpClient, headers: () => List[(String, String)]) extends jvm.HttpClient {
  override def newWebSocketBuilder(): jvm.WebSocket.Builder = {
    val builder = jdk.newWebSocketBuilder()
    headers().foreach((k, v) => builder.header(k, v))
    builder
  }

  override def cookieHandler(): Optional[CookieHandler] = jdk.cookieHandler()
  override def connectTimeout(): Optional[Duration] = jdk.connectTimeout()
  override def followRedirects(): jvm.HttpClient.Redirect = jdk.followRedirects()
  override def proxy(): Optional[ProxySelector] = jdk.proxy()
  override def sslContext(): SSLContext = jdk.sslContext()
  override def sslParameters(): SSLParameters = jdk.sslParameters()
  override def authenticator(): Optional[Authenticator] = jdk.authenticator()
  override def version(): jvm.HttpClient.Version = jdk.version()
  override def executor(): Optional[Executor] = jdk.executor()
  override def send[T](request: jvm.HttpRequest, handler: jvm.HttpResponse.BodyHandler[T]): jvm.HttpResponse[T] =
    jdk.send(request, handler)
  override def sendAsync[T](request: jvm.HttpRequest,
                            handler: jvm.HttpResponse.BodyHandler[T]): CompletableFuture[jvm.HttpResponse[T]] =
    jdk.sendAsync(request, handler)
  override def sendAsync[T](request: jvm.HttpRequest, handler: jvm.HttpResponse.BodyHandler[T],
                            push: jvm.HttpResponse.PushPromiseHandler[T]): CompletableFuture[jvm.HttpResponse[T]] =
    jdk.sendAsync(request, handler, push)
}
