# Native plugin adapter guide

Amazon Pay, external payment entities, and UPI Turbo are host-adapter
interfaces. This package does not ship Razorpay's separate plugin binaries. The
host application must install exact plugin versions, implement the native
adapter interface, and register adapters before React Native creates the
`RazorpayCustomUI` module.

These capabilities remain prerelease until the repository's plugin and device
matrix passes.

## Shared rules

- Register adapters during native application startup, before creating the
  React Native bridge.
- Pin every Razorpay plugin dependency exactly. Do not use `+`, CocoaPods
  ranges, or unbounded Swift Package Manager requirements.
- Keep plugin classes and callbacks inside native code. Do not expose them to
  JavaScript.
- Invoke every callback exactly once. Late or duplicate callbacks are ignored
  by the package, but the adapter should still stop its own work.
- Return generic messages and structured safe fields. Never return or log PAN,
  CVV, expiry, OTP, VPA, contact data, signatures, session tokens, raw account
  dictionaries, or raw plugin errors.
- Map user cancellation to `E_CANCELLED`. Use `E_PAYMENT_FAILED` for a terminal
  payment failure and `E_SDK` for plugin or integration failure.
- Do not fall back to hosted Checkout when a plugin is missing.
- Treat Activity destruction as temporary host loss. Drop the Activity
  reference and stop host-bound work, then accept a later Activity attachment.
  Bridge invalidation and explicit UPI Turbo destruction are terminal.

## Android registration

Android exposes a factory because each React Native bridge needs fresh adapter
instances. Register it from `Application.onCreate`.

```kotlin
import com.sadbytes.razorpaycustomui.host.NativeHostAdapters
import com.sadbytes.razorpaycustomui.host.RazorpayCustomUIHostAdapterFactory
import com.sadbytes.razorpaycustomui.host.RazorpayCustomUIHostRegistry

override fun onCreate() {
  super.onCreate()

  RazorpayCustomUIHostRegistry.register(
    RazorpayCustomUIHostAdapterFactory { applicationContext ->
      NativeHostAdapters(
        amazonPay = MerchantAmazonPayAdapter(applicationContext),
        upiTurbo = MerchantUpiTurboAdapter(applicationContext),
      )
    }
  )
}
```

`AmazonPayHostAdapter` wraps one payment call. `UpiTurboHostAdapter` owns the
plugin session for one bridge and implements initialization, session updates,
accounts, balance, PIN, TPV, mandates, payment, clear, and destroy.

Both interfaces can receive the current Activity through `attachActivity`,
release it through `detachActivity`, and receive Activity results through
`onActivityResult`. The package attaches an Activity that already exists when
the React Native module starts, detaches it when that host is destroyed, and
attaches the replacement on resume. Do not keep an Activity after
`detachActivity`. Activity-dependent operations reject `E_UNAVAILABLE` until
an Activity attaches successfully.

Amazon Pay receives the public Razorpay key through
`pay(keyId, options, callback)`. The older `pay(options, callback)` method stays
available for source compatibility, and the default overload delegates to it.
New adapters should override the keyed overload and keep the key in memory only
for the active SDK call.

The factory must return new bridge-owned adapter instances. Do not return one
mutable process-global UPI Turbo session. Activity destruction rejects pending
work but does not destroy the adapter. UPI Turbo must be initialized again
after the replacement Activity attaches. A timeout also leaves the adapter
available for a clean retry. The package calls `destroy()` once when the bridge
invalidates or JavaScript explicitly destroys UPI Turbo.
`RazorpayCustomUIHostRegistry.clear()` removes the factory for future bridges;
the application remains responsible for resources outside returned adapter
instances.

## iOS registration

iOS uses an application-scoped registry. Register adapters in the app delegate
before the React Native bridge creates native modules.

```objective-c
#import <RazorpayCustomUI/RZPNativePluginRegistry.h>

- (BOOL)application:(UIApplication *)application
    didFinishLaunchingWithOptions:(NSDictionary *)launchOptions
{
  RZPNativePluginRegistry *registry = RZPNativePluginRegistry.sharedRegistry;
  [registry registerAmazonPayAdapter:[MerchantAmazonPayAdapter new]];
  [registry registerUPITurboAdapter:[MerchantUPITurboAdapter new]];
  [registry registerExternalPaymentEntity:[MerchantExternalEntity new]
                                      forID:@"merchant_entity"];

  return [super application:application
      didFinishLaunchingWithOptions:launchOptions];
}
```

The registry owns registered objects. Bridge modules borrow them and release
only bridge work during invalidation. Call the matching unregister method when
the application permanently removes an adapter. Unregistration calls optional
`destroy` exactly once. Replacing a registered adapter also releases the
displaced object. Register or replace adapters only during an application
lifecycle boundary when no plugin operation is active; replacement is not a
live-session migration mechanism.

The UPI Turbo adapter must call completion on the main queue or permit the
package to marshal it there. A completion belongs to the invocation that
created it. An adapter must not reuse a completion for a later request.

## Payment callback shape

Payment adapters return a payment ID and may return order ID, signature, and
safe metadata. The package extracts typed identifiers and filters the remaining
dictionary through a fail-closed allowlist. Unknown plugin fields do not cross
the JavaScript seam.

Applications send the payment and order identifiers to a trusted server. The
server verifies payment state and signature before fulfillment.

## Missing adapters

When no adapter is registered, the public Promise rejects with
`E_UNAVAILABLE`. This is a configuration result, not a signal to open another
checkout implementation.

## Required acceptance before production

- missing adapter and replacement behavior;
- success, failure, cancellation, timeout, and duplicate callback;
- bridge reload while work is pending;
- background and foreground transitions;
- one interactive payment across normal payment, OTP, Amazon Pay, external
  payment, and UPI Turbo;
- no sensitive value in logs, errors, or public raw data;
- a later payment starts after every terminal path.
