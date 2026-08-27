# Agent guide

This repository is a production payment boundary. Prefer narrow, reviewable
changes and preserve the public contract unless an issue explicitly authorizes
a breaking release.

## Read order

1. Read this file and `.agents/issues/README.md`.
2. Claim the first unblocked issue; do not skip its dependencies.
3. Read every reference linked by that issue from `.agents/reference/`.
4. Inspect the relevant native SDK interface from the paths in
   `.agents/reference/01-native-api-inventory.md`.
5. Implement, test, and update the issue's status and evidence.

## Architectural invariants

- The public entry point is `createRazorpayCustomUI({ keyId })`.
- Public capabilities are grouped under stable nouns such as `payments`,
  `cards`, `upi`, and `subscriptions`. Extend a namespace; do not add unrelated
  top-level functions.
- The Codegen seam remains transport-only: `invoke(operation, payloadJson)`.
  Operation names are namespaced and versioned (`capability.action.v1`).
- TypeScript validates explicit platform envelopes and decodes them into the
  stable cross-platform contract. Native code owns SDK lifecycle,
  Activity/ViewController access, and callback settlement.
- Exactly one Promise is settled exactly once for every invocation.
- Only one interactive payment may be active per React Native bridge.
- Never use dynamic native dependency versions.
- Do not silently fall back from Custom UI to hosted Checkout.
- Do not expose Razorpay's obfuscated classes or platform-specific callbacks.

Adding a Codegen method or changing an existing operation payload requires an
architecture note in `.agents/reference/05-codegen-and-packaging.md`. Prefer a
new operation version when semantics change.

## Source organization and code shape

- Organize source by cohesive module, not filename prefix. Related client files
  live in `src/client/`; related contract files live in `src/contract/`. Do not
  recreate loose families such as `client.android.ts`, `client.shared.ts`, or
  `contract.ios.ts` at the `src/` root.
- Keep `src/` root reserved for genuine package seams: the public entry point,
  public types while they fit one file, and the Codegen spec. When a concept
  grows into a family of files, give it one plainly named directory.
- Put Metro platform selectors inside their module as `index.android.ts`,
  `index.ios.ts`, and `index.ts`. Selectors must stay thin: choose the platform
  adapter and delegate to shared implementation; do not duplicate capability
  construction or request mapping in them.
- Keep truly shared behavior shared. Do not use `Platform.OS` branches or one
  catch-all function that guesses which native payload shape it received.
  Android and iOS adapters must decode one explicit, documented envelope each.
- Prefer directional names such as `parse`, `serialize`, `encode`, and `decode`.
  Do not add generic `normalize*` helpers that mix validation, platform
  detection, field mapping, and fallback behavior.
- Optimize for locality without fragmenting the implementation. A module should
  hide meaningful behavior behind a small interface; avoid pass-through files,
  speculative interfaces, and one-function directories. Thin Metro selectors
  plus package and Codegen entry points are the exceptions because those seams
  require pass-through files.
- Prefer imports through a module's folder interface. Keep implementation files
  private to the module unless another module genuinely needs their interface.
- Treat `index.ts`, `shared.ts`, `common.ts`, `helpers.ts`, and `utils.ts` as
  growth warnings, not default destinations. When unrelated capability logic
  starts accumulating, extract it into a capability-named file inside the same
  module. Do not create one-file folders before that improves locality.
- Apply the deletion test before adding an interface or adapter: if deleting it
  makes complexity disappear instead of relocating it to multiple callers, it
  is shallow machinery. Apart from required framework seams, introduce an
  adapter interface only when there are at least two real adapters, normally a
  production SDK adapter and a test fake.
- Keep native entry modules thin. Group parsing, lifecycle, SDK adapters, and
  capability implementations into plainly named packages/directories once they
  require multiple files; do not accumulate a flat pile of prefixed classes or
  a single giant dispatcher.
- Test through the module interface. Contract tests should use exact Android and
  iOS fixtures from the pinned SDK interfaces, proving each adapter separately
  and shared behavior once.

## Security invariants

- Never accept, store, or log a Razorpay Key Secret.
- Never log PAN, CVV, OTP, VPA, contact details, signatures, or raw payloads.
- Payment callbacks are not proof of payment. Applications must verify payment
  state and signatures on a trusted server.
- Preserve native SDK error data only after redacting sensitive fields.
- Changes that affect card or OTP handling require tests and a security review.

## Source precedence

1. Public interfaces in the pinned native binaries.
2. Razorpay's official platform documentation and release metadata.
3. Razorpay's maintained standard React Native wrapper for packaging patterns.
4. The legacy `react-native-customui` wrapper only as a bug/reference sample.
5. Somoi only as a consumer and regression fixture, never as the package API.

## Commands

```sh
bun install --frozen-lockfile
bun run lint
bun run typecheck
bun run test:ci
bun run build
bun run verify
```

Run relevant Android tests/builds on every native change. Run iOS builds and
device tests when working on macOS.

## Deferred iOS verification

This repository's agent environment is Linux-only. Missing Xcode, CocoaPods,
simulator, or physical-iOS execution does not block an issue from being marked
complete when all implementation, contract, Linux, and Android acceptance work
is complete.

- Record every deferred iOS build or device check in
  `.agents/reference/07-ios-verification-checklist.md` before completing the
  issue. Include the originating issue, exact command or user flow, expected
  result, required fixture/account/device, and why Linux cannot verify it.
- Keep this as one cumulative checklist so the maintainer can run all iOS checks
  in one macOS session. Do not scatter the only record across issue evidence.
- In issue evidence, label Linux results as verified and unavailable iOS results
  as deferred to the iOS checklist. Never imply that an iOS build or device flow
  passed.
- A future macOS run should record date, environment, and result beside each
  checklist item. Failures reopen the originating issue or create a focused
  follow-up issue before release.
- Release hardening still requires the accumulated iOS checklist to pass. This
  deferral changes development issue completion, not the release quality bar.

## Change discipline

- Use `apply_patch` for edits and preserve unrelated worktree changes.
- Add contract tests before implementing a new operation.
- Update the native API inventory when bumping either SDK.
- Add release notes for any user-visible behavior or type change.
- Do not publish, tag, push, or change package ownership unless explicitly
  requested.

## A note from Antarip

I like ambitious ideas, simple systems, and software that feels obvious. Do not preserve complexity just because it already exists. Do not introduce machinery because it looks architecturally impressive. Understand the real constraint, then fight for the smallest model that makes the correct behavior unsurprising.

Channel both "measure twice, cut once" and "yagni". Fight scope creep. Try to honor the dev's intent in both a minimal and realistic fashion.

The rest of this document is meant to help you navigate the codebase and make changes effectively. Think of these instructions less as "hard rules", more as "good defaults". The developer's preferences should be able to override anything here.
