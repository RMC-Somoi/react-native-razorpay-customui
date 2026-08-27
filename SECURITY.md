# Security policy

## Supported versions

This package has not completed its first production release. No published
version is currently supported for a production payment path. Security fixes
land on `main` while release hardening is in progress.

The release warning in `README.md` remains in force until the Android and iOS
device matrix, the deferred iOS checklist, and issue 009 pass.

## Reporting a vulnerability

Do not open a public issue for a suspected vulnerability. Email
`iamantarip@gmail.com` with the subject
`@sadbytes/react-native-razorpay-customui security report`.

Include:

- the affected version or commit;
- the smallest reproduction that does not contain live payment credentials;
- the impact and the platform involved;
- whether the report includes payment data or another person's information;
- a safe contact method for follow-up.

Do not send a Razorpay Key Secret, production PAN, CVV, OTP, VPA, contact
details, signatures, access tokens, raw payment callbacks, or live merchant
data. Use synthetic fixtures and Razorpay test mode.

The maintainer should acknowledge a report within 3 working days, confirm the
initial severity within 7 working days, and agree on disclosure timing before
publication. These are response targets, not a bug bounty promise.

## Package security rules

- A Razorpay Key ID is public mobile configuration. A Key Secret is server-only
  and the package rejects secret-shaped payload keys.
- Applications create orders and verify payment state on a trusted server.
- A native callback is not proof of payment.
- The package must not persist or log PAN, CVV, expiry, OTP, VPA, contact data,
  signatures, tokens, or raw callbacks.
- Public callback and error data uses a fail-closed allowlist.
- One React Native bridge may own only one interactive payment at a time.
- Every invocation settles exactly once, including cancellation, host loss,
  timeout, bridge invalidation, and synchronous native exceptions.
- Native Razorpay dependencies use exact versions. Every upgrade requires a
  public-interface inventory, clean consumer install, native builds, and device
  acceptance.

## Merchant responsibilities

This wrapper does not reduce PCI DSS scope created by collecting card data in a
React Native application. Merchants must obtain their own PCI, privacy, and
payment-flow review. Never fulfill an order from a client callback alone.
