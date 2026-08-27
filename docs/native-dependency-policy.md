# Native dependency policy

Inventory date: 2026-08-26

The npm package is MIT licensed. That license does not replace the licenses or
terms attached to Razorpay's native SDKs and optional payment plugins.

## Production dependency graph

| Platform | Artifact | Version | Upstream license metadata |
| --- | --- | --- | --- |
| Android | `com.razorpay:customui-core` | `3.10.15` exact | Proprietary |
| Android | `com.razorpay:core` | `1.0.18` transitive exact | Proprietary |
| iOS | `razorpay-customui-pod` | `2.2.1` exact | MIT |
| iOS | `razorpay-core-pod` | `1.0.9` exact | MIT |
| Android example fallback runtime | `io.github.react-native-community:jsc-android` | `2026004.0.1` exact | BSD-2-Clause |

The Android license values come from the POMs published with those exact Maven
Central artifacts. The iOS license values come from the podspecs and `LICENSE`
file in Razorpay's official `2.2.1` source tag. Optional Amazon Pay, external
payment, and UPI Turbo plugins are not dependencies of this package. A host that
installs them must review and record each plugin's own license and terms.

This inventory is not legal advice. Application owners remain responsible for
Razorpay's service terms, SDK terms, notices, and any third-party dependencies
included in their final application.

## Update procedure

1. Select an explicit Android artifact version and an explicit iOS pod version.
   Do not use Gradle `+`, CocoaPods ranges, or unbounded package requirements.
2. Resolve the complete native graph and record every Razorpay artifact,
   version, license declaration, tag, and binary checksum.
3. Inspect the public interfaces in the shipped AARs and XCFrameworks. Update
   `.agents/reference/01-native-api-inventory.md` before changing adapters.
4. Diff every selector and callback used by this package. Add a new versioned
   transport operation if semantics change; do not mutate a v1 envelope.
5. Run JavaScript contract tests, Android unit tests, Android release assembly,
   iOS foundation tests, and clean consumer builds from the packed tarball.
6. Run the real-device payment, OTP, cancellation, host-loss, and plugin matrix.
   A simulator or unit fixture does not satisfy payment acceptance.
7. Update the podspec, Gradle file, README, changelog, dependency inventory,
   deferred iOS checklist, and this document in the same review.

Do not release an SDK update while any required platform or device result is
missing. Record unavailable iOS work in the cumulative checklist instead of
describing it as passed.
