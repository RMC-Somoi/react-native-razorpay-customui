# Changelog

## Unreleased

- Rename the npm package from `react-native-razorpay-customui` to
  `@sadbytes/react-native-razorpay-customui` and identify it as an unofficial,
  independently maintained integration. Brand the example application IDs
  under `com.sadbytes.razorpaycustomui.example`.
- Move the Android library and Codegen package from `com.razorpaycustomui` to
  `com.sadbytes.razorpaycustomui`.
- Implement `sdk.getVersions()`, `paymentMethods.get()`, `upi.getApps()`, and
  `cards.validate()` on Android and iOS.
- Return one flat cross-platform UPI app shape, including recurring-app
  discovery where supported by the pinned native SDKs.
- Preserve unmodeled payment-method fields under `raw` and return card network
  and expected-length metadata when the native SDK provides them.
- Implement direct Custom UI payment submission on Android and iOS for card,
  netbanking, wallet, UPI intent, and recurring payloads.
- Add typed payment-instrument fields, stable success/cancellation/failure
  results, recursive callback redaction, and one-active-payment enforcement.
- Add extended native capability bindings for VPA validation, Android GPay
  registration, recommendations, subscription amount lookup, bank/wallet logos,
  Android CRED installation, iOS CRED payment, and iOS external payment entity
  registration.
- Add host-adapter-gated Amazon Pay and UPI Turbo contracts. Missing native
  plugin registration rejects `E_UNAVAILABLE`; the package does not add
  unpinned plugin dependencies or fall back to hosted Checkout.
- Rebind Android host adapters idempotently after Activity recreation, detach
  the old Activity before replacement, forward results only for the current
  Activity, and keep adapters reusable after operation timeouts. Only explicit
  UPI Turbo destruction or bridge invalidation destroys bridge-owned adapters.
- Centralize Android non-interactive SDK ownership so host teardown and bridge
  invalidation reject pending calls with `E_UNAVAILABLE`, fence late callbacks,
  and release SDK instances exactly once.
- Implement the complete native card OTP lifecycle on both platforms, including
  explicit flow state, per-invocation callback identity, cancellation, resend,
  redirect, terminal settlement, and stale-callback rejection.
- Fix Android card OTP submission to settle from the SDK payment listener, add
  deadlines to every pending OTP phase, and release native ownership after
  timeouts or redirect failures.
- Keep Android card OTP bank redirects alive until the SDK reports terminal
  payment success or failure, with bounded timeout and teardown settlement.
- Share one interactive-operation coordinator across standard payment, card
  OTP, Amazon Pay, external payment, and UPI Turbo paths.
- Reject recursive Key Secret aliases before the native SDK boundary and filter
  native success and error dictionaries through fail-closed recursive
  allowlists.
- Make Android payment redaction authoritative at the native boundary, preserve
  native-approved nested payment metadata in TypeScript, and use separate
  fail-closed policies for UPI Turbo results, VPA status data, and errors.
- Validate payment amounts, currencies, method-specific fields, SDK envelopes,
  payment identifiers, error codes, and JSON-safe values at runtime.
- Require card CVV and method-specific payment fields in the public TypeScript
  contract. Validate typed payment-method discovery options and drop unknown
  top-level keys instead of forwarding them to native SDKs.
- Decode native response JSON from `unknown` through operation-specific
  runtime decoders. Reject malformed SDK-version and payment-success envelopes,
  including wrong-typed optional payment identifiers.
- Use one canonical payment-success decoder across payment-producing clients.
  Typed identifiers now come only from documented top-level envelope fields.
- Replace inferred UPI Turbo action rules with explicit account, PIN, TPV, and
  mandate serializers. Reject malformed known object fields consistently in
  TypeScript, Android, and iOS, and require exact keyed clear/destroy payloads.
- Centralize native request readers and harden iOS callback serialization so
  malformed SDK or plugin values reject safely instead of raising Objective-C
  exceptions or crossing the bridge as unchecked shapes.
- Pin Android Custom UI `3.10.15`, Android Core `1.0.18`, iOS Custom UI `2.2.1`,
  and iOS Core `1.0.9` exactly. Source the Android Custom UI version once for
  dependency resolution and runtime reporting. Enforce it as a strict Gradle
  requirement so host and transitive dependencies cannot select another
  version.
- Support React Native `>=0.79.0 <0.87.0` while pinning development, the
  example, and their React Native companion packages to `0.86.0`. Accept React
  `^19.0.0` and Node 18 or newer for consumers. CI installs the packed package
  in the official React Native 0.79.0 template and assembles its New
  Architecture Android app; the pinned example verifies Android on 0.86.0.
- Set the CocoaPods deployment target and documented device matrix to iOS 15.1.
- Add public API compile fixtures, a 32-operation native coverage manifest,
  package-content checks, dependency audit policy, Android release tests, and
  Linux-runnable iOS Foundation tests in CI.
- Fail fast on duplicate Android operation handlers and verify the Android
  manifest from constants that are actually bound to handlers.
- Include the referenced security, native dependency, and host-adapter guides
  in the package tarball while excluding internal audit and agent artifacts.
- Replace the example's console logging with a guarded payment console that
  validates test inputs, times out verification requests, prevents concurrent
  submissions, clears transient values, and renders only safe status fields.
