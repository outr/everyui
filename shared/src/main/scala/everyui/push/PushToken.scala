package everyui.push

/** What the server needs to push to this app, to send it as it is: `service` "webpush" with `value` the browser's
  * subscription as JSON (`{"endpoint": ..., "expirationTime": ..., "keys": {"p256dh": ..., "auth": ...}}`, what a Web
  * Push library sends to with the app's VAPID key), "fcm" with `value` the device's FCM registration token, or "apns" with
  * `value` the token an iPhone or an iPad has from Apple's push service, in hex ("apns-sandbox" for a build signed for
  * development, whose pushes go to api.sandbox.push.apple.com). */
case class PushToken(service: String, value: String)
