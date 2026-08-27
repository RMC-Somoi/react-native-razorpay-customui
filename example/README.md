# Razorpay Custom UI test console

This React Native 0.79-or-newer example is a test-mode integration console for
the package's public API. It uses the New Architecture and Hermes. It does not
ship a merchant key, order, session token, or backend.

The console covers SDK versions, payment-method discovery, UPI app discovery
and selection, VPA validation, card metadata, UPI intent, native card OTP,
recommendations, subscriptions, CRED availability, Amazon Pay, and UPI Turbo
adapter initialization. Result cards show short allowlisted summaries. They do
not render or log raw native callbacks or sensitive values.

## Required fixtures

Use a Razorpay test account and disposable test data. Production credentials
do not belong in this app.

- Enter a publishable Key ID beginning with `rzp_test_`. Never enter or bundle a
  Key Secret.
- Create orders and subscriptions on a trusted test backend. The order amount
  must match the amount in the console.
- Configure the order endpoint to accept `POST` JSON with `amount` in currency
  subunits and `currency`, then return `{ "orderId": "order_..." }`. The
  console also accepts a manually pasted server-created test order ID.
- Use HTTPS. Local development also permits `localhost`, `127.0.0.1`, and the
  Android emulator host alias `10.0.2.2`. A physical device needs a reachable
  HTTPS endpoint.
- Card metadata and OTP eligibility use Razorpay's documented test Visa
  `4111111111111111`, expiry `12/30`, and CVV `123`. The UI identifies it only
  as the test Visa ending `1111`.
- Use test VPAs and issuer OTP fixtures supplied for the merchant account. VPA
  and OTP fields are masked. The console clears VPA after validation and OTP
  after submit or cancel, including failed attempts.
- UPI Turbo needs a short-lived test session token from the backend. The field
  is masked and cleared after every initialization attempt. The app does not
  persist it.
- Amazon Pay and UPI Turbo need the separate native plugin dependencies and host
  adapters described in `../docs/native-plugin-adapters.md`. With no adapter,
  the expected result is `E_UNAVAILABLE`. The package never opens hosted
  Checkout as a fallback.

The example holds test inputs in React component memory for the current app
session. It does not write them to storage or send them to logs. Avoid screen
recording while sensitive fields contain data.

## Run the app

From the repository root:

```sh
bun install --frozen-lockfile
bun run example start
```

In another terminal:

```sh
bun run example android
# or, on macOS
bun run example ios
```

For iOS, install pods after cloning or changing native dependencies:

```sh
cd example/ios
bundle install
bundle exec pod install
```

## Native discovery configuration

Android declares an intent query for the `upi` scheme in
`android/app/src/main/AndroidManifest.xml`. Keep a production app's package
visibility rules aligned with the UPI apps it intends to offer.

iOS declares representative UPI schemes under `LSApplicationQueriesSchemes`
in `ios/RazorpayCustomuiExample/Info.plist`. Add only the schemes the app
supports. On iOS, `upi.getApps()` exposes Razorpay's shortcode through the
cross-platform `packageName` field and the console passes that value back to
`payments.submit()`.

Simulators rarely provide a useful UPI intent fixture. Use physical devices for
UPI discovery, deep-link return, issuer apps, background transitions, and
process recreation.

## Safe test sequence

1. Enter the test Key ID, amount, and order endpoint. Fetch a fresh order.
2. Read SDK versions and discover payment methods.
3. Discover UPI apps, select one, and submit a UPI intent.
4. Verify the order on the backend. A native success callback alone does not
   prove payment.
5. For card OTP, fetch a new order, check eligibility, request OTP data, then
   test submit, resend, redirect, or cancel according to the native state.
6. Run host-adapter probes only with the matching native test fixture. Treat
   `E_UNAVAILABLE` as a missing integration, not a payment failure.

Only one interactive payment may run at a time. Controls disable while an
operation is pending. Keep the app foregrounded unless the matrix row calls for
a background or recreation test.

## Device matrix

Record device model, OS version, app architecture, installed UPI app version,
merchant fixture, date, and outcome for every run. Never paste callback data,
VPA, OTP, card data, contact details, signature, or session token into evidence.

| Platform fixture                                                   | Capability run           | Required checks                                                                                  |
| ------------------------------------------------------------------ | ------------------------ | ------------------------------------------------------------------------------------------------ |
| Android API 24 physical device, Hermes, New Architecture           | discovery and validation | SDK versions, methods, card metadata, valid and invalid VPA, zero and multiple UPI apps          |
| Latest supported Android physical device, Hermes, New Architecture | UPI intent               | selected app launch, deep-link return, cancel, background and foreground, process recreation     |
| Android minimum and latest fixtures                                | native card OTP          | eligible and ineligible, OTP data, incorrect OTP, resend, submit, redirect, cancel, timeout      |
| iOS 15.1 physical device, Hermes, New Architecture                 | discovery and validation | SDK versions, methods, card metadata, valid and invalid VPA, shortcode selection                 |
| Latest supported iOS physical device, Hermes, New Architecture     | UPI intent               | selected app launch, URL-scheme return, cancel, background and foreground, process recreation    |
| iOS minimum and latest fixtures                                    | native card OTP          | eligible and ineligible, OTP data, incorrect OTP, resend, submit, redirect, cancel, timeout      |
| Each supported platform with no plugin adapters                    | extended probes          | Amazon Pay and UPI Turbo return `E_UNAVAILABLE`; no hosted Checkout opens                        |
| Each supported platform with real pinned plugin adapters           | extended probes          | success, failure, cancel, timeout, duplicate callback, bridge reload, and later payment recovery |

Run each interactive row with both user cancellation and success where the
fixture permits it. After backgrounding or recreating the process, confirm that
the old Promise cannot settle a newer operation and a fresh payment can start.

## Verification commands

From the repository root:

```sh
bun run lint
bun run typecheck
bun run build
./example/android/gradlew -p example/android :app:assembleDebug
```

On macOS, run the checked-in iOS foundation suite:

```sh
bun run test:ios:foundation
```

That command installs the frozen workspace and bundled CocoaPods dependencies,
selects an available iPhone simulator, and runs the shared foundation tests
with code signing disabled. Simulator and unit checks do not replace the
physical-device payment matrix.

## Result handling

Payment and OTP terminal summaries deliberately omit payment IDs, signatures,
raw data, and error details. A real application should send typed payment and
order identifiers to its trusted server, verify payment state and signature
there, and fulfill only after that verification succeeds.
