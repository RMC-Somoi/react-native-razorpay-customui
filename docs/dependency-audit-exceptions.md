# Dependency audit exceptions

Review date: 2026-08-26

This file records the advisories excluded by `bun run audit:ci`. An exception
does not mean the vulnerable package is safe. It records why the repository
cannot update it today and what ends the exception.

## `image-size` denial of service advisories

- `GHSA-w3rx-r6r6-pgpr`
- `GHSA-5p2g-fcmc-qvqq`

Dependency path:

```text
react-native 0.86.0 / @react-native/metro-config 0.86.0
  -> metro 0.84.4
    -> image-size ^1.0.2
      -> image-size 1.2.1
```

The advisories affect ICNS, JXL, and HEIF image parsing and can hang a developer
or CI Metro process on a crafted asset. `image-size` has no patched release as
of the review date. The npm registry's latest release is 2.0.2, and the
advisories cover versions through 2.0.2.

The dependency is in the example and development toolchain. It is not a runtime
JavaScript dependency of the published library. The repository must still treat
images in source changes and dependencies as untrusted review inputs.

Owner: package maintainer

Expiry condition: remove both ignores as soon as Metro resolves a patched
`image-size` release or stops using the vulnerable parser. Review on every React
Native or Metro update and before publication.

## Closed advisory

The 2026-08-26 audit originally reported
`GHSA-gh4j-gqv2-49f6` in `fast-xml-parser` 4.5.7. Updating the React Native
community CLI development tools from 20.1.0 to 20.2.0 moved the resolved parser
to the patched 5.x line. CI does not ignore this advisory.
