# Audit remediation plan

Date: 2026-08-26

Source audit: `docs/package-audit-2026-08-26.html`

This plan converts every audit finding into a code change, regression test, and
release gate. It preserves the public factory, capability namespaces, and the
single Codegen transport method. It does not mark device or iOS acceptance as
passed without the required environment.

## Implementation status

| Finding | Source and automated-test status                                   | Remaining release evidence                                         |
| ------- | ------------------------------------------------------------------ | ------------------------------------------------------------------ |
| C-01    | Complete                                                           | Real Android plugin/payment concurrency matrix                     |
| C-02    | Complete                                                           | macOS XCTest and real UPI Turbo adapter run                        |
| H-01    | Complete                                                           | macOS XCTest                                                       |
| H-02    | Complete                                                           | None beyond the standard device matrix                             |
| H-03    | Complete with honest optional Android payment evidence             | Inspect real Android OTP terminal callbacks with merchant fixtures |
| H-04    | Complete                                                           | Bridge reload with real registered plugins                         |
| H-05    | Complete in CI configuration and fixtures                          | Run the new macOS job                                              |
| H-06    | Complete                                                           | Device log and callback corpus inspection                          |
| H-07    | Complete                                                           | Device boundary confirmation                                       |
| M-01    | Exact source pins and interface audit complete                     | CocoaPods install, archive, simulator, and device checks           |
| M-02    | Complete                                                           | None beyond supported payment device flows                         |
| M-03    | Complete                                                           | Observe CI cache invalidation once in the hosted runner            |
| M-04    | One React Native compatibility range declared: `>=0.79.0`          | Validate the range through normal consumer release checks          |
| M-05    | Patched where possible; two exact Metro exceptions documented      | Remove exceptions when upstream ships a fix                        |
| M-06    | Adapter contracts, ownership, security rules, and fakes complete   | Real plugin/account acceptance                                     |
| M-07    | Shared lifecycle/filter modules and 32-operation manifest complete | None beyond platform release gates                                 |

The implementation is ready for automated integration review. It is not ready
for publication because the macOS, physical-device, and private-plugin gates
listed in the final section have not run.

## Delivery order

The changes follow the repository queue even though later issue source already
exists.

1. Repair payment security and shared interactive ownership under issue 005.
2. Repair OTP contracts and terminal result semantics under issue 006.
3. Repair plugin lifecycle, callback ownership, and adapter documentation under
   issue 007.
4. Expand the example and device matrix under issue 008.
5. Finish CI, compatibility, dependencies, security policy, and package checks
   under issue 009.

Issue 005 still requires real Android payment acceptance. Issues 006 and 007
remain blocked in the tracker until their dependencies and device checks pass.
Implementation may proceed now, but status must stay honest.

## Non-negotiable design rules

- One bridge owns one interactive-operation coordinator. Every payment path
  claims that coordinator before opening UI or invoking a payment plugin.
- Every asynchronous callback carries the identity of the operation that
  created it. A timeout or stale callback cannot act on a later invocation.
- Native fixtures are inputs to TypeScript decoder tests. Separate suites must
  not invent different envelopes.
- Public payment and error metadata is allowlisted. Unknown native fields do
  not cross the package seam by default.
- Secret-shaped keys are rejected recursively in TypeScript and native
  dispatch. Errors never include the rejected value.
- Public request validation rejects impossible payment states before native
  invocation.
- Exact SDK versions, tested React Native versions, and unavailable checks are
  stated literally in documentation and package metadata.

## C-01: Android plugin payments bypass shared interactive ownership

Mapped issue: 005 and 007

### Reproduction

Construct the module with fake normal-payment, Amazon Pay, and UPI Turbo
adapters. Start one payment and leave its callback pending. A second payment in
another capability currently starts instead of rejecting `E_BUSY`.

### Implementation

- Pass the existing `InteractiveOperationCoordinator` into
  `WalletOperations` and `UpiTurboOperations`.
- Claim the caller's existing `Settlement` before Amazon Pay and UPI Turbo
  payment adapter invocation.
- Let settlement terminal cleanup release the shared claim. Do not add a second
  busy flag.
- Keep non-interactive UPI Turbo account, balance, PIN, TPV, mandate, clear, and
  destroy calls outside the interactive coordinator.
- On adapter throw, timeout, host destruction, or bridge invalidation, settle
  once and release the claim once.

### Regression tests

- Normal payment active, then Amazon Pay rejects `E_BUSY`.
- Amazon Pay active, then normal payment rejects `E_BUSY`.
- OTP flow active, then UPI Turbo payment rejects `E_BUSY`.
- UPI Turbo payment success, failure, throw, timeout, and host destruction each
  release the claim for the next payment.
- Non-interactive UPI Turbo calls continue while no plugin payment is active.

### Acceptance

No pair of Android interactive payment capabilities can overlap on one bridge.
Every terminal path leaves the coordinator idle.

## C-02: iOS UPI Turbo stale callbacks act on newer invocations

Mapped issue: 007

### Reproduction

Start operation A, fire its timeout, start operation B, then deliver A's SDK
completion. The current implementation reads the shared `pendingSettlement`
and settles B. A late initialize callback can also mark the adapter initialized.

### Implementation

- Replace the free `pendingSettlement` and timeout pair with a pending-operation
  module that owns a unique generation, settlement, timeout cancellation, and
  optional success state change.
- Capture the pending-operation identity in every adapter callback and timeout.
- Ignore completions whose identity is no longer current.
- Apply `initialized = YES` or `NO` only after the operation identity is claimed
  for terminal settlement.
- Convert synchronous Objective-C exceptions from adapter calls into `E_SDK`
  and clear the matching pending operation immediately.

### Regression tests

- Timeout A, begin B, complete A, confirm B remains pending.
- Timeout initialize A, begin initialize B, complete A, confirm initialized
  remains false and B remains pending.
- Complete B after stale A, confirm B settles once.
- Adapter throw rejects immediately and does not leave `E_BUSY` state.
- Duplicate callbacks and callback-after-invalidate are ignored.

### Acceptance

Only the callback or timeout that owns the current generation can mutate UPI
Turbo state or settle its Promise.

## H-01: iOS OTP native envelopes disagree with TypeScript decoders

Mapped issue: 006

### Reproduction

- Decode native cancel output `{ "cancelled": true }`; the public decoder
  currently throws `E_SDK`.
- Decode native redirect payment output `{ "paymentId": "...", "data": {} }`;
  the public decoder currently throws `E_SDK`.

### Implementation

- Keep cancel as a non-breaking public `{ success: true }` result by teaching
  the iOS decoder to require native `cancelled: true`.
- Treat redirect as a terminal payment result when the iOS payment delegate
  supplies a payment envelope.
- Add a public `CardOtpTerminalResult` that retains `success` and may include a
  typed `payment`. Existing `result.success` callers remain valid.
- Use the same terminal result for OTP submit where native supplies payment
  data.
- Document exact Android and iOS envelopes in the Codegen and packaging note.

### Regression tests

- Feed the exact Objective-C cancel fixture into the iOS TypeScript decoder.
- Feed exact payment success, failure, cancellation, and malformed redirect
  fixtures into the iOS TypeScript decoder.
- Assert Android cancel and redirect fixtures remain unchanged.
- Assert public client methods return the stable terminal result.

### Acceptance

Every envelope emitted by the iOS OTP module is accepted by its TypeScript
decoder, and malformed envelopes still reject `E_SDK`.

## H-02: Native error codes are lost at the TypeScript seam

Mapped issue: 006 and 007

### Reproduction

Pass native errors with `E_INVALID_STATE` and `E_OTP_FAILED` through
`toRazorpayCustomUIError`. Both currently become `E_SDK`.

### Implementation

- Define one runtime readonly set containing every
  `RazorpayCustomUIErrorCode`.
- Make error parsing use that set.
- Add an exhaustiveness test that enumerates every public code.
- Add native-shaped client rejection fixtures for OTP and UPI Turbo state
  errors.

### Acceptance

Every declared public error code survives native rejection unchanged. Unknown
codes still become `E_SDK`.

## H-03: OTP terminal completion lacks verifiable payment data

Mapped issue: 006

### Reproduction

iOS receives a payment ID and response dictionary but returns only
`{ success: true }`. Android maps `onOtpSubmitError(false)` to the same boolean
without a payment ID, order ID, or signature.

### Implementation

- Preserve iOS payment data in `CardOtpTerminalResult.payment`.
- Do not claim that Android's `onOtpSubmitError(false)` proves payment success.
  Name and document it as OTP submission acceptance until device evidence shows
  a verifiable terminal callback.
- Inspect the pinned Android binary and real device callback sequence for a
  supported payment-result callback. If the SDK supplies one, route it through
  the existing `PaymentSuccess` encoder. If it does not, keep `payment`
  optional and tell callers to query their server using the server-created
  order ID.
- Never synthesize a payment ID or signature.

### Regression tests

- iOS OTP submit and redirect preserve payment ID, order ID, and signature in
  the typed payment result while redacting them from raw data as documented.
- Android OTP submit returns success without fabricated payment metadata.
- Documentation tests or examples never fulfill an order from the boolean.

### Acceptance

iOS terminal OTP results are directly verifiable. Android semantics are honest
and device evidence records whether the pinned SDK can provide a payment
result.

## H-04: iOS plugin registry retains destroyed adapters

Mapped issue: 007

### Reproduction

Register an adapter, create bridge A, invalidate bridge A, create bridge B, and
request the adapter again. The singleton currently retains the object that
bridge A destroyed.

### Implementation

- Make registry ownership app-scoped. Registration and unregistration own
  adapter destruction.
- Bridge modules borrow registered adapters and must not destroy app-owned
  instances during ordinary bridge invalidation.
- Bridge invalidation rejects pending work and releases bridge references.
- Explicit public `upiTurbo.destroy()` may destroy the adapter session only if
  the adapter interface defines session recreation. It must not leave a dead
  object registered.
- Add registry replacement behavior that destroys the displaced adapter once.

### Regression tests

- Bridge A invalidation followed by bridge B use does not return a destroyed
  adapter.
- Register replacement and unregister destroy each adapter exactly once.
- Pending bridge work rejects once during invalidation.
- External entity registration follows the same ownership rule.

### Acceptance

Registry lifetime, bridge lifetime, and adapter session lifetime are distinct
and tested. No destroyed adapter survives in the registry.

## H-05: Test suites do not verify the shipped cross-layer contract

Mapped issue: 005 through 009

### Implementation

- Add exact native response fixtures to a shared test-fixture directory that is
  not shipped in the npm package.
- Run those fixtures through Android and iOS TypeScript decoders.
- Add Android unit-test tasks to CI before the example build.
- Run `bun run test:ios:foundation` in the macOS job.
- Keep the example build after native tests so a passing unit suite cannot hide
  integration compile failures.
- Fix Turborepo inputs before relying on native build cache hits.

### Acceptance

CI fails when a native encoder changes without its TypeScript decoder. Both
native unit suites run in CI. Missing macOS or device evidence remains visible.

## H-06: Sensitive data filtering fails open

Mapped issue: 005, 006, and 007

### Reproduction

Pass `customer_contact`, `upi_vpa`, `session_token`, and `cardholder_name`
through the current redactor. All four fields survive.

### Implementation

- Replace public success and error `data` filtering with a documented allowlist
  of payment identifiers and non-sensitive SDK metadata.
- Extract typed payment ID, order ID, and signature before filtering. Signature
  remains available only in its typed field for server verification.
- Put one redaction module on each native platform and one in TypeScript.
- Delete capability-local copies after callers use the shared module.
- Recursively drop unknown keys. Arrays recurse under the same rule.
- Preserve generic SDK numeric codes and stable reason categories only when
  they are safe and useful.

### Regression tests

- A corpus covers common names, aliases, punctuation, casing, nested objects,
  and arrays for PAN, CVV, expiry, OTP, VPA, contact, email, names, tokens,
  signatures, session data, and account numbers.
- Unknown fields are absent by default.
- Typed payment fields remain correct.
- Failure messages never contain raw SDK payloads.

### Acceptance

An unrecognized native field cannot cross the public seam. All payment and
plugin paths use the same platform redaction module.

## H-07: Secret-shaped keys enter native payloads

Mapped issue: 005 and 009

### Reproduction

Serialize a payment request with `nativeOptions.key_secret`. The field currently
appears in the native payload.

### Implementation

- Add recursive secret-key validation to the TypeScript invocation path so it
  covers all public `JsonObject` options.
- Canonicalize case and punctuation. Reject `key_secret`, `keySecret`,
  `razorpay_key_secret`, and `secret_key` variants.
- Repeat the validation in Android and iOS dispatch before capability handlers.
- Reject with `E_INVALID_ARGUMENT` and a generic message that names no value.

### Regression tests

- Test top-level, nested, array-contained, case, underscore, dash, and spaced
  variants.
- Confirm `keyId` and benign fields containing the word `secretary` pass.
- Confirm native direct invocation cannot bypass the rule.

### Acceptance

No public or direct native invocation can transport a Key Secret-shaped field.

## M-01: iOS dependency inventory is stale

Mapped issue: 009

### Implementation

- Download and inspect the official CocoaPods 2.2.1 package and Core 1.0.9
  public interfaces.
- Diff every selector used by the package against the pinned 2.1.5 interfaces.
- If the required interfaces remain compatible, update the podspec to exact
  2.2.1 and 1.0.9 pins, update version reporting, inventory, packaging note,
  README, changelog, and iOS checklist.
- If an interface changed, keep the old pin and record a focused adapter plan.
- Do not claim the upgrade passed until macOS install, XCTest, simulator build,
  archive, and device flows pass.

### Acceptance

The dependency decision matches current official distribution metadata and has
an exact, reproducible graph.

## M-02: Payment validation accepts impossible requests

Mapped issue: 005

### Implementation

- Require amount to be a finite positive integer in currency subunits.
- Require a three-letter uppercase currency code and non-empty order ID.
- Validate method-specific fields: card needs complete card data, netbanking
  needs bank, wallet needs wallet, UPI collect needs VPA, and UPI intent needs
  an app identifier.
- Reject incompatible fields from other methods.
- Add runtime type guards so plain JavaScript callers receive
  `RazorpayCustomUIError(E_INVALID_ARGUMENT)`, not `TypeError`.
- Preserve documented `nativeOptions` after secret-key validation, with typed
  fields winning collisions.

### Acceptance

Invalid states fail in TypeScript before native invocation. All supported
payment examples continue to serialize to the pinned SDK keys.

## M-03: Native build cache ignores nested source

Mapped issue: 009

### Implementation

- Replace `src/*.ts` and `src/*.tsx` with recursive source inputs in both native
  tasks.
- Include Codegen configuration, native package metadata, scripts used by the
  task, and lockfiles.
- Exclude generated output and build directories explicitly.
- Add a small CI check that reports the dry-run cache key inputs for review.

### Acceptance

Changing any file under `src/client`, `src/contract`, or `src/types` invalidates
Android and iOS native build tasks.

## M-04: React Native compatibility claim is untested

Mapped issue: 009

### Implementation

- Tighten the initial peer range to the versions actually compiled by CI, or
  add isolated consumer fixtures for the claimed minimum and current versions.
- Prefer a minimum/current matrix. Each fixture installs the packed tarball and
  imports only the public package interface.
- Build Android release for both fixtures. Build iOS on macOS.
- Record New Architecture, Hermes, Node, JDK, Gradle, Xcode, and CocoaPods
  versions.
- Inventory Gradle 10 deprecations and fix package-owned warnings.

### Acceptance

Package metadata claims only versions that CI compiles. Expanding the range
requires a passing fixture, not an assumption.

## M-05: Development dependency advisories

Mapped issue: 009

### Implementation

- Trace `image-size` and `fast-xml-parser` to their direct toolchain owners.
- Prefer compatible direct dependency updates. Use lockfile overrides only when
  the owning package's supported range and tests prove compatibility.
- Run the full verify and native build suite after updates.
- Add `bun audit` to release CI with an allowlist file for documented,
  non-runtime exceptions that have an owner and review date.

### Acceptance

No unreviewed high advisory remains. Any temporary exception states why the
package cannot reach the vulnerable code, who owns the update, and when it
expires.

## M-06: Host-adapter capabilities lack a usable integration contract

Mapped issue: 007 and 008

### Implementation

- Add one native adapter guide with Android and iOS registration code,
  dependency pinning, registration timing, callback rules, thread rules,
  ownership, teardown, error mapping, and security requirements.
- Mark Amazon Pay, external payments, and UPI Turbo as adapter interfaces until
  real plugin and device acceptance passes.
- Add fake debug adapters to native tests. Do not ship private Razorpay plugin
  artifacts or pretend the fake is a payment implementation.
- Add example screens that explain missing-adapter errors and link to setup.

### Acceptance

A host application can implement and register each adapter without reading the
package implementation. The guide states exactly what the package does not
provide.

## M-07: Cross-cutting implementation is duplicated

Mapped issue: 005 through 009

### Implementation

- Deepen the existing lifecycle modules. One platform operation runner owns
  operation identity, timeout, settlement, and teardown behind a small
  interface.
- Deepen the payment-data module. One platform implementation owns safe field
  extraction and allowlisted public data.
- Keep capability request mapping local. Do not create generic helpers that
  guess capability semantics.
- Add an asserted operation manifest test across TypeScript, Android, and iOS.
- Apply the deletion test to every new module. Removing it must force lifecycle
  or security logic back into multiple callers.

### Acceptance

There is one implementation per platform for each cross-cutting guarantee.
Capability modules remain responsible for their own state and SDK calls.

## Documentation and release completeness

Mapped issue: 008 and 009

### Implementation

- Replace stale "future capability" text with the actual 32-operation table.
- Remove the nonexistent issue link.
- Add `SECURITY.md` with supported versions, private reporting instructions,
  payment-data handling, and response expectations.
- Document exact native dependency licenses and the SDK update procedure.
- Expand the example beyond four actions without putting payment logic in
  `App.tsx`.
- Add loading, disabled, error, cancellation, and accessibility states.
- Record Android package visibility and iOS URL-scheme requirements.
- Add public type compatibility checks and package-content assertions.

### Acceptance

The README, example, package metadata, and CI describe the same supported
capabilities and versions. No release warning is removed until the device and
iOS checklists pass.

## Verification gates

### Agent-runnable gates

```sh
bun install --frozen-lockfile
bun run lint
bun run typecheck
bun run test:ci
bun run build
./example/android/gradlew -p example/android \
  :sadbytes_react-native-razorpay-customui:test \
  :sadbytes_react-native-razorpay-customui:assembleRelease \
  :app:assembleDebug
bun pm pack --dry-run --ignore-scripts
bun audit # expected to report only the two documented Metro/image-size advisories
bun run audit:ci
git diff --check
```

### Deferred release gates

- `bun run test:ios:foundation` on macOS.
- Clean CocoaPods install and iOS simulator build or archive.
- Android and iOS real test-mode payment and OTP matrices.
- Real plugin/account flows for Amazon Pay, external entities, and UPI Turbo.
- Minimum and current React Native consumer builds on both platforms.

## Parallel implementation ownership

- TypeScript workstream: H-01, H-02, H-03 TypeScript portion, H-06 TypeScript
  portion, H-07 TypeScript portion, and M-02.
- Android workstream: C-01, H-06 Android portion, H-07 Android portion, and
  focused lifecycle/security tests.
- iOS workstream: C-02, H-01 native fixtures, H-04, H-06 iOS portion, H-07 iOS
  portion, and focused lifecycle/security tests.
- Root integration workstream: H-05, M-01, M-03 through M-07 integration,
  documentation, package metadata, issue evidence, conflict resolution, and the
  complete verification suite.
