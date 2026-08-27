import { spawnSync } from 'node:child_process';
import {
  cpSync,
  mkdtempSync,
  mkdirSync,
  readFileSync,
  rmSync,
  symlinkSync,
  writeFileSync,
} from 'node:fs';
import { tmpdir } from 'node:os';
import path from 'node:path';
import { createRequire } from 'node:module';
import { fileURLToPath } from 'node:url';

import { describe, expect, test } from 'vitest';

const __filename = fileURLToPath(import.meta.url);
const __dirname = path.dirname(__filename);
const require = createRequire(import.meta.url);
const packageRoot = path.resolve(__dirname, '..');
const packageJsonPath = path.join(packageRoot, 'package.json');
const packageJson = JSON.parse(readFileSync(packageJsonPath, 'utf8')) as {
  description: string;
  devDependencies?: Record<string, string>;
  engines?: Record<string, string>;
  files?: string[];
  name: string;
  peerDependencies?: Record<string, string>;
  publishConfig?: {
    access?: string;
  };
  version: string;
};
const examplePackageJson = JSON.parse(
  readFileSync(path.join(packageRoot, 'example', 'package.json'), 'utf8')
) as {
  dependencies?: Record<string, string>;
  devDependencies?: Record<string, string>;
  engines?: Record<string, string>;
};
const reactNativePackageJson = JSON.parse(
  readFileSync(require.resolve('react-native/package.json'), 'utf8')
) as {
  engines?: Record<string, string>;
  peerDependencies?: Record<string, string>;
  version: string;
};
let packedFilesCache: string[] | undefined;

function getDryRunPackedFiles(): string[] {
  if (packedFilesCache !== undefined) {
    return packedFilesCache;
  }

  const result = spawnSync(
    'bun',
    ['pm', 'pack', '--dry-run', '--ignore-scripts'],
    {
      cwd: packageRoot,
      encoding: 'utf8',
    }
  );

  expect(result.status, result.stderr || result.stdout).toBe(0);

  packedFilesCache = result.stdout
    .split('\n')
    .map((line) => line.match(/^packed\s+\S+\s+(.+)$/)?.[1])
    .filter((file): file is string => file !== undefined)
    .sort();
  return packedFilesCache;
}

function copyPackedFilesInto(
  packageInstallRoot: string,
  files: string[]
): void {
  for (const file of files) {
    const source = path.join(packageRoot, file);
    const destination = path.join(packageInstallRoot, file);

    mkdirSync(path.dirname(destination), { recursive: true });
    cpSync(source, destination, { recursive: true });
  }
}

describe('published package autolinking', () => {
  test('identifies the public package as an unofficial Sadbytes release', () => {
    expect(packageJson.name).toBe('@sadbytes/react-native-razorpay-customui');
    expect(packageJson.description).toMatch(/^Unofficial /);
    expect(packageJson.publishConfig?.access).toBe('public');

    const readme = readFileSync(path.join(packageRoot, 'README.md'), 'utf8');
    expect(readme).toContain(
      'It is not affiliated\n> with, endorsed by, or maintained by Razorpay.'
    );
  });

  test('matches the installed React Native compatibility requirements', () => {
    const versionParts = reactNativePackageJson.version.split('.');
    const major = Number(versionParts.at(0));
    const minor = Number(versionParts.at(1));
    const nextMinor = `${major}.${minor + 1}.0`;

    expect(packageJson.devDependencies?.['react-native']).toBe(
      reactNativePackageJson.version
    );
    expect(packageJson.peerDependencies?.['react-native']).toBe(
      `>=${reactNativePackageJson.version} <${nextMinor}`
    );
    expect(examplePackageJson.dependencies?.['react-native']).toBe(
      reactNativePackageJson.version
    );

    const reactRange = reactNativePackageJson.peerDependencies?.react;
    expect(packageJson.peerDependencies?.react).toBe(reactRange);
    expect(packageJson.devDependencies?.react).toBe(reactRange);
    expect(examplePackageJson.dependencies?.react).toBe(reactRange);

    const reactTypesRange =
      reactNativePackageJson.peerDependencies?.['@types/react'];
    expect(packageJson.devDependencies?.['@types/react']).toBe(reactTypesRange);
    expect(examplePackageJson.devDependencies?.['@types/react']).toBe(
      reactTypesRange
    );

    expect(packageJson.engines?.node).toBe(
      reactNativePackageJson.engines?.node
    );
    expect(examplePackageJson.engines?.node).toBe(
      reactNativePackageJson.engines?.node
    );
  });

  test('uses one Android Custom UI SDK version for dependency and reporting', () => {
    const buildGradle = readFileSync(
      path.join(packageRoot, 'android', 'build.gradle'),
      'utf8'
    );
    const moduleSource = readFileSync(
      path.join(
        packageRoot,
        'android',
        'src',
        'main',
        'java',
        'com',
        'sadbytes',
        'razorpaycustomui',
        'RazorpayCustomUIModule.kt'
      ),
      'utf8'
    );

    expect(buildGradle.match(/3\.10\.15/g)).toHaveLength(1);
    expect(buildGradle).toContain('customUiSdkVersion: "3.10.15"');
    expect(buildGradle).toContain(
      'implementation("com.razorpay:customui-core")'
    );
    expect(buildGradle).toContain(
      'strictly(RazorpayCustomUI.customUiSdkVersion)'
    );
    expect(buildGradle).toContain(
      'buildConfigField "String", "RAZORPAY_CUSTOM_UI_SDK_VERSION", "\\"${RazorpayCustomUI.customUiSdkVersion}\\""'
    );
    expect(buildGradle).not.toMatch(
      /getExtOrDefault\(["']customUiSdkVersion["']\)/
    );
    expect(moduleSource).toContain(
      'BuildConfig.RAZORPAY_CUSTOM_UI_SDK_VERSION'
    );
    expect(moduleSource).not.toContain('3.10.15');
  });

  test('packs native dependency entry files for real-file installs', () => {
    expect(packageJson.files).not.toContain('react-native.config.js');

    const packedFiles = getDryRunPackedFiles();

    expect(packedFiles).not.toContain('react-native.config.js');
    expect(packedFiles).toContain('README.md');
    expect(packedFiles).toContain('RazorpayCustomUI.podspec');
    expect(packedFiles).toContain('android/build.gradle');
    expect(packedFiles).toContain('android/src/main/AndroidManifest.xml');
    expect(packedFiles).toContain(
      'android/src/main/java/com/sadbytes/razorpaycustomui/RazorpayCustomUIPackage.kt'
    );
    expect(packedFiles.some((file) => file.startsWith('src/client/'))).toBe(
      true
    );
    expect(packedFiles.some((file) => file.startsWith('src/contract/'))).toBe(
      true
    );
    expect(packedFiles.some((file) => file.startsWith('src/types/'))).toBe(
      true
    );
    expect(packedFiles).not.toContain(
      'android/src/test/java/com/sadbytes/razorpaycustomui/lifecycle/RazorpaySdkOwnerTest.kt'
    );
    expect(packedFiles.some((file) => file.startsWith('ios/__tests__/'))).toBe(
      false
    );
    expect(packedFiles.some((file) => file.includes('__tests__'))).toBe(false);
    expect(packedFiles.some((file) => file.startsWith('.agents/'))).toBe(false);
    expect(packedFiles).toContain('SECURITY.md');
    expect(packedFiles).toContain('docs/native-dependency-policy.md');
    expect(packedFiles).toContain('docs/native-plugin-adapters.md');
    expect(packedFiles).not.toContain('docs/package-audit-2026-08-26.html');
    expect(packedFiles).not.toContain(
      'docs/audit-remediation-plan-2026-08-26.md'
    );
  });

  test('is visible to React Native autolinking from a packed package directory', () => {
    const packedFiles = getDryRunPackedFiles();
    const fixtureRoot = mkdtempSync(
      path.join(tmpdir(), 'razorpay-customui-autolink-')
    );
    const appRoot = path.join(fixtureRoot, 'app');
    const installedPackageRoot = path.join(
      appRoot,
      'node_modules',
      packageJson.name
    );

    try {
      mkdirSync(path.join(appRoot, 'node_modules'), { recursive: true });
      symlinkSync(
        path.join(packageRoot, 'node_modules', 'react-native'),
        path.join(appRoot, 'node_modules', 'react-native'),
        'dir'
      );
      copyPackedFilesInto(installedPackageRoot, packedFiles);

      const appPackageJson = {
        dependencies: {
          [packageJson.name]: packageJson.version,
          'react-native': '0.86.0',
        },
        private: true,
      };
      const serializedAppPackageJson = `${JSON.stringify(
        appPackageJson,
        null,
        2
      )}\n`;
      writeFileSync(
        path.join(appRoot, 'package.json'),
        serializedAppPackageJson
      );

      const loadConfig = require('@react-native-community/cli-config')
        .default as
        | ((options: { projectRoot: string }) => {
            dependencies: Record<
              string,
              {
                platforms: {
                  android?: {
                    packageImportPath?: string;
                    packageInstance?: string;
                  } | null;
                  ios?: {
                    podspecPath?: string;
                  } | null;
                };
                root: string;
              }
            >;
          })
        | undefined;

      expect(loadConfig).toBeDefined();

      const dependency = loadConfig!({ projectRoot: appRoot }).dependencies[
        packageJson.name
      ];

      expect(dependency).toBeDefined();
      if (dependency === undefined) {
        throw new Error(
          `${packageJson.name} was not discovered by autolinking`
        );
      }

      expect(dependency.root).toBe(installedPackageRoot);
      expect(dependency.platforms.android?.packageImportPath).toBe(
        'import com.sadbytes.razorpaycustomui.RazorpayCustomUIPackage;'
      );
      expect(dependency.platforms.android?.packageInstance).toBe(
        'new RazorpayCustomUIPackage()'
      );
      expect(dependency.platforms.ios?.podspecPath).toBe(
        path.join(installedPackageRoot, 'RazorpayCustomUI.podspec')
      );
    } finally {
      rmSync(fixtureRoot, { force: true, recursive: true });
    }
  }, 15000);
});
