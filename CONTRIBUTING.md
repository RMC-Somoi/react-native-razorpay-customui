# Contributing

Contributions are always welcome, no matter how large or small!

We want this community to be friendly and respectful to each other. Please follow it in all your interactions with the project. Before contributing, please read the [code of conduct](./CODE_OF_CONDUCT.md).

## Development workflow

This project is a monorepo managed using [Bun workspaces](https://bun.sh/docs/install/workspaces). It contains the following packages:

- The library package in the root directory.
- An example app in the `example/` directory.

To get started, install the Bun version declared by `packageManager` in
`package.json`. The React Native tooling also requires the Node.js version in
[`.nvmrc`](./.nvmrc).

Run Bun in the root directory to install the dependencies for every workspace:

```sh
bun install --frozen-lockfile
```

Commit `bun.lock` whenever dependencies change. CI uses frozen installs and
rejects a stale lockfile.

The [example app](/example/) demonstrates usage of the library. You need to run it to test any changes you make.

It is configured to use the local version of the library, so any changes you make to the library's source code will be reflected in the example app. Changes to the library's JavaScript code will be reflected in the example app without a rebuild, but native code changes will require a rebuild of the example app.

If you want to use Android Studio or Xcode to edit the native code, you can open the `example/android` or `example/ios` directories respectively in those editors. To edit the Objective-C or Swift files, open `example/ios/RazorpayCustomuiExample.xcworkspace` in Xcode and find the source files at `Pods > Development Pods > react-native-razorpay-customui`.

To edit the Java or Kotlin files, open `example/android` in Android studio and find the source files at `react-native-razorpay-customui` under `Android`.

You can use various commands from the root directory to work with the project.

To start the packager:

```sh
bun run example start
```

To run the example app on Android:

```sh
bun run example android
```

To run the example app on iOS:

```sh
bun run example ios
```

To confirm that the app is running with the new architecture, you can check the Metro logs for a message like this:

```sh
Running "RazorpayCustomuiExample" with {"fabric":true,"initialProps":{"concurrentRoot":true},"rootTag":1}
```

Note the `"fabric":true` and `"concurrentRoot":true` properties.

Make sure your code passes TypeScript:

```sh
bun run typecheck
```

To check for linting errors, run the following:

```sh
bun run lint
```

To fix formatting errors, run the following:

```sh
bun run lint --fix
```



### Scripts

The `package.json` file contains various scripts for common tasks:

- `bun install`: install dependencies.
- `bun run typecheck`: type-check files with TypeScript.
- `bun run lint`: lint files with [ESLint](https://eslint.org/).
- `bun run test:ci`: run Vitest once with coverage.
- `bun run example start`: start the Metro server for the example app.
- `bun run example android`: run the example app on Android.
- `bun run example ios`: run the example app on iOS.
  
### Sending a pull request

> **Working on your first pull request?** You can learn how from this _free_ series: [How to Contribute to an Open Source Project on GitHub](https://app.egghead.io/playlists/how-to-contribute-to-an-open-source-project-on-github).

When you're sending a pull request:

- Prefer small pull requests focused on one change.
- Verify that linters and tests are passing.
- Review the documentation to make sure it looks good.
- Follow the pull request template when opening a pull request.
- For pull requests that change the API or implementation, discuss with maintainers first by opening an issue.
