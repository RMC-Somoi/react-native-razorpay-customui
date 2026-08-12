# react-native-razorpay-customui

New Architecture React Native bindings for Razorpay Custom UI on Android and iOS.

> [!WARNING]
> This repository is in foundation stage. The typed API and native build seams
> exist, but payment operations intentionally reject with `E_NOT_IMPLEMENTED`
> until their ordered implementation issues are completed. Do not publish a
> production release from the current state.

## Goals

- Keep checkout UI in React Native while Razorpay's native SDKs execute payments.
- Support React Native's New Architecture through Codegen and TurboModules.
- Expose Promise-based, typed operations instead of process-global event emitters.
- Normalize Android and iOS payloads before they reach application code.
- Pin native SDK versions so installs remain reproducible.

## Supported baseline

- React Native 0.79 or newer with the New Architecture enabled.
- Android API 24 or newer.
- iOS 13 or newer.
- Android Razorpay Custom UI SDK `3.10.15`.
- iOS Razorpay Custom UI CocoaPod `2.1.5`.

The iOS SDK also has an SPM-only `2.2.0` distribution. Adopting it in a
reusable React Native package requires an explicit packaging decision and is
tracked in `.agents/issues/003-ios-sdk-adapter.md`.

## Installation

Installation instructions will be enabled with the first production release.
For local development:

```sh
bun install --frozen-lockfile
bun run verify
```

Run the New Architecture example application with:

```sh
bun run example android
bun run example ios
```

## Public API shape

```ts
import { createRazorpayCustomUI } from 'react-native-razorpay-customui';

const razorpay = createRazorpayCustomUI({ keyId: 'rzp_test_...' });

const methods = await razorpay.paymentMethods.get({ currency: 'INR' });
const apps = await razorpay.upi.getApps();
const card = await razorpay.cards.validate('4111111111111111');
const payment = await razorpay.payments.submit({
  amount: 12500,
  currency: 'INR',
  orderId: 'order_created_on_your_server',
  method: 'upi',
  nativeOptions: { vpa: 'customer@bank' },
});
```

The client-and-namespace convention is designed for additive expansion. Future
native capabilities can be added under `subscriptions`, `recommendations`,
`wallets`, `externalPayments`, and `upiTurbo` without changing this entry point.

The TurboModule has one versioned JSON dispatcher rather than one Codegen method
per native SDK function. The complete public types live in `src/types.ts`;
native SDK dictionaries are validated and normalized at the TypeScript/native
boundary.

## Security model

- Create Razorpay orders and verify payment signatures on a trusted server.
- Never bundle a Razorpay Key Secret in a mobile application.
- Never log PAN, CVV, VPA, OTP, contact data, or complete payment payloads.
- Treat payment success callbacks as untrusted until server-side verification.
- Review PCI DSS scope before collecting card details in React Native UI.

## Development

Read [AGENTS.md](./AGENTS.md) before changing the module. The ordered work queue
is in `.agents/issues/README.md`, and source references are in
`.agents/reference/`.

See [CONTRIBUTING.md](./CONTRIBUTING.md) for development and verification
commands.

## License

MIT. Razorpay's native SDKs have their own licenses and terms.
