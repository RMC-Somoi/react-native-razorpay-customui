# @sadbytes/react-native-razorpay-customui

Unofficial React Native bindings for Razorpay Custom UI on Android and iOS,
maintained by Sadbytes.

> [!IMPORTANT]
> This is an independent, community-maintained package. It is not affiliated
> with, endorsed by, or maintained by Razorpay.

> [!WARNING]
> This repository is still completing its ordered release-hardening work. Do
> not publish a production release until the device matrix and deferred iOS
> checklist pass.

## Goals

- Keep checkout UI in React Native while Razorpay's native SDKs execute payments.
- Support React Native's New Architecture through Codegen and TurboModules.
- Expose Promise-based, typed operations instead of process-global event emitters.
- Normalize Android and iOS payloads before they reach application code.
- Pin native SDK versions so installs remain reproducible.

## Supported baseline

- React Native 0.79.x through 0.86.x with the New Architecture enabled.
- React `^19.0.0`.
- Node 18 or newer.
- Android API 24 or newer.
- iOS 15.1 or newer.
- Android Razorpay Custom UI SDK `3.10.15`.
- Android Razorpay Core SDK `1.0.18`.
- iOS Razorpay Custom UI CocoaPod `2.2.1`.
- iOS Razorpay Core CocoaPod `1.0.9`.

The Razorpay native graph is pinned exactly. The public React Native peer range
is `>=0.79.0 <0.87.0`. Development and the example pin React Native `0.86.0`.
The repository pins Node `24.13.0` in `.nvmrc`. CI installs the packed npm
tarball into the official React Native 0.79.0 template and assembles its New
Architecture Android app; the pinned example provides the React Native 0.86.0
Android build. The 0.79.0 consumer check does not compile iOS.
Razorpay's native dependency licenses and the mandatory update procedure are
recorded in [the native dependency policy](./docs/native-dependency-policy.md).

## Installation

Installation instructions will be enabled with the first production release.
For local development:

```sh
bun install --frozen-lockfile
bun run verify
```

When testing this package from an Expo/Bun consumer app before it is published,
prefer keeping a reproducible `file:` dependency and overriding the React Native
autolinking root from the consumer app:

```js
// react-native.config.js in the consumer app
const path = require('path');

module.exports = {
  dependencies: {
    '@sadbytes/react-native-razorpay-customui': {
      root: path.resolve(
        __dirname,
        '../path/to/react-native-razorpay-customui'
      ),
    },
  },
};
```

Bun's `file:` materialization can create a real package directory whose files
are symlinks; Expo's React Native autolinking ignores those symlinked native
files on both Android and iOS. The consumer `root` override points Expo at the
real checkout while the dependency remains lockfile-reproducible.

For throwaway local-only testing, Bun's registered link workflow also works:

```sh
cd ../path/to/react-native-razorpay-customui
bun link

cd ../path/to/consumer-app
bun link @sadbytes/react-native-razorpay-customui
```

Run the New Architecture example application with:

```sh
bun run example android
bun run example ios
```

## Public API shape

```ts
import { createRazorpayCustomUI } from '@sadbytes/react-native-razorpay-customui';

const razorpay = createRazorpayCustomUI({ keyId: 'rzp_test_...' });

const methods = await razorpay.paymentMethods.get({ currency: 'INR' });
const apps = await razorpay.upi.getApps();
const recurringApps = await razorpay.upi.getApps({ recurring: true });
const card = await razorpay.cards.validate('4111111111111111');
const payment = await razorpay.payments.submit({
  amount: 12500,
  currency: 'INR',
  orderId: 'order_created_on_your_server',
  method: 'upi',
  flow: 'intent',
  upiAppPackageName: apps[0]?.packageName,
});
```

`payments.submit()` invokes Custom UI directly; it never falls back to hosted
Checkout. Card, netbanking, wallet, UPI intent, and recurring requests use the
same method with method-specific fields:

```ts
await razorpay.payments.submit({
  amount: 12500,
  currency: 'INR',
  orderId: 'order_created_on_your_server',
  method: 'card',
  card: {
    number: '4111111111111111',
    expiryMonth: '12',
    expiryYear: '30',
    cvv: '123',
    name: 'Test Customer',
  },
});

await razorpay.payments.submit({
  amount: 12500,
  currency: 'INR',
  orderId: 'order_created_on_your_server',
  method: 'netbanking',
  bank: 'HDFC',
});

await razorpay.payments.submit({
  amount: 12500,
  currency: 'INR',
  orderId: 'order_created_on_your_server',
  method: 'wallet',
  wallet: 'payzapp',
});

await razorpay.payments.submit({
  amount: 12500,
  currency: 'INR',
  orderId: 'order_created_on_your_server',
  method: 'upi',
  flow: 'intent',
  upiAppPackageName: 'com.phonepe.app', // use the identifier returned by getApps()
  recurring: true,
  customerId: 'cust_created_on_your_server',
});
```

Card fields are serialized to the flattened Custom UI SDK keys. The typed API
does not add hosted Checkout presentation fields such as `theme` or `prefill`.
Use `nativeOptions` only for a documented Custom UI SDK field not yet modeled;
known typed fields always win. Requests are checked before native dispatch:
`amount` must be a positive integer in the currency's smallest unit, `currency`
must be an uppercase three-letter code, and each payment method must include
its required typed instrument fields. Recursive server-secret key names are
rejected in typed and native option dictionaries.

Success resolves with `razorpayPaymentId`, optional `razorpayOrderId` and
`razorpaySignature`, and a recursively redacted `data` dictionary. Cancellation
rejects with `RazorpayCustomUIError` code `E_CANCELLED`; another simultaneous
interactive payment rejects with `E_BUSY`. Other SDK payment failures reject
with `E_PAYMENT_FAILED` and only redacted structured details.

Native card OTP is an explicit stateful flow:

```ts
const eligibility = await razorpay.cards.otp.getEligibility({
  amount: 12500,
  currency: 'INR',
  orderId: 'order_created_on_your_server',
  method: 'card',
  card: {
    number: '4111111111111111',
    expiryMonth: '12',
    expiryYear: '30',
    cvv: '123',
  },
});

if (eligibility.isEligible) {
  await razorpay.cards.otp.getData();
  const terminal = await razorpay.cards.otp.submit({ otp: '123456' });

  // iOS supplies this when its payment delegate completes. Android's pinned
  // OTP callback may return success without payment identifiers.
  if (terminal.payment) {
    await verifyOnYourServer(terminal.payment.razorpayPaymentId);
  }
}
```

The flow also exposes `resend()`, `redirect()`, and `cancel()`. A terminal
`success: true` without `payment` is not proof of payment. In that case, query
the trusted server using the server-created order ID. OTP values are transient
and must not be logged, persisted, or displayed after submission.

The client-and-namespace convention keeps additive capabilities under stable
nouns. The current package includes `subscriptions`, `recommendations`,
`wallets`, `externalPayments`, and `upiTurbo` without changing the entry point.

The TurboModule has one versioned JSON dispatcher rather than one Codegen method
per native SDK function. The complete public types live under `src/types/`;
native SDK dictionaries are validated and normalized at the TypeScript/native
boundary.

### Public capability reference

| Namespace          | Methods                                                                                                | Availability                                                  |
| ------------------ | ------------------------------------------------------------------------------------------------------ | ------------------------------------------------------------- |
| `sdk`              | `getVersions()`                                                                                        | Android and iOS                                               |
| `paymentMethods`   | `get(options?)`                                                                                        | Android and iOS                                               |
| `payments`         | `submit(request)`                                                                                      | Android and iOS                                               |
| `cards`            | `validate(number)`                                                                                     | Android and iOS                                               |
| `cards.otp`        | `getEligibility`, `getData`, `submit`, `resend`, `redirect`, `cancel`                                  | Android and iOS; terminal evidence differs as described above |
| `upi`              | `getApps`, `validateVpa`                                                                               | Android and iOS                                               |
| `upi`              | `isUserRegisteredOnGPay`                                                                               | Android only                                                  |
| `recommendations`  | `get(options?)`                                                                                        | Android and iOS                                               |
| `subscriptions`    | `getAmount(request)`                                                                                   | Android and iOS; request options differ                       |
| `assets`           | `getBankLogo`, `getWalletLogo`, `getWalletSquareLogo`                                                  | Android and iOS                                               |
| `wallets`          | `isCredInstalled`                                                                                      | Android only                                                  |
| `wallets`          | `payWithCred`                                                                                          | iOS only                                                      |
| `wallets`          | `payWithAmazonPay`                                                                                     | Registered host adapter required                              |
| `externalPayments` | `submit`                                                                                               | iOS only; registered entities required                        |
| `upiTurbo`         | `initialize`, `updateSession`, account/balance/PIN/TPV/mandate operations, payment, `clear`, `destroy` | Registered host adapter required                              |

## Capability support

All operations use the pinned native SDKs above. Unsupported capabilities reject
with `E_UNAVAILABLE`; payment operations never fall back to hosted Checkout.

| Capability                                                    | Android               | iOS                        |
| ------------------------------------------------------------- | --------------------- | -------------------------- |
| VPA validation                                                | Supported             | Supported                  |
| GPay registration check                                       | Supported             | Unavailable                |
| Recommendations                                               | Supported             | Supported                  |
| Subscription amount                                           | `subscriptionId` only | ID or options dictionary   |
| Bank/wallet logos                                             | Supported             | Supported                  |
| CRED installation                                             | Supported             | Unavailable                |
| CRED payment                                                  | Unavailable           | Supported                  |
| Amazon Pay                                                    | Host-adapter gated    | Host-adapter gated         |
| External payment entity registration                          | Unavailable           | Supported with `entityIds` |
| UPI Turbo lifecycle/accounts/balance/PIN/TPV/mandates/payment | Host-adapter gated    | Host-adapter gated         |

Amazon Pay and UPI Turbo require the host application to install Razorpay's
separate plugin dependencies and register native adapters. This library does
not add unpinned plugin dependencies or emulate missing plugin behavior. See
[the native plugin adapter guide](./docs/native-plugin-adapters.md) for
registration, ownership, callback, and teardown rules.

`paymentMethods.get()` preserves the complete native dictionary under `raw`,
including SDK fields that this version does not model. `upi.getApps()` returns
one flat shape on both platforms; on iOS, `packageName` contains Razorpay's
`shortcode`, which is the identifier used for UPI submission. Add the UPI URL
schemes your application supports to `LSApplicationQueriesSchemes`, and add an
Android package-visibility query for the `upi` scheme. The example includes a
representative configuration, but production applications should keep their
allow-list aligned with the apps they intend to show.

## Security model

- Create every order on a trusted server. A native success callback is not
  proof of payment; send its IDs to that server and verify payment state and
  the signature before fulfillment.
- Never bundle a Razorpay Key Secret in a mobile application.
- Never log PAN, CVV, expiry, VPA, OTP, contact data, signatures, tokens,
  complete payment payloads, or complete error details.
- Treat payment success callbacks as untrusted until server-side verification.
- Collecting card data in React Native can place the application and merchant
  environment in PCI DSS scope. Obtain an appropriate PCI review before
  enabling card entry; this wrapper does not reduce that responsibility.

Report suspected vulnerabilities through [SECURITY.md](./SECURITY.md), never a
public issue containing payment or merchant data.

## Development

Read [AGENTS.md](./AGENTS.md) before changing the module. The ordered work queue
is in `.agents/issues/README.md`, and source references are in
`.agents/reference/`.

See [CONTRIBUTING.md](./CONTRIBUTING.md) for development and verification
commands.

## License

MIT. Razorpay's native SDKs have their own licenses and terms.
