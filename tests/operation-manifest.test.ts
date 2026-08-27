import { readFileSync, readdirSync, statSync } from 'node:fs';
import path from 'node:path';
import { fileURLToPath } from 'node:url';

import { describe, expect, test } from 'vitest';

import { operations } from '../src/contract';

const repositoryRoot = path.resolve(
  path.dirname(fileURLToPath(import.meta.url)),
  '..'
);
const versionedOperationPattern =
  /[A-Za-z][A-Za-z0-9]*(?:\.[A-Za-z][A-Za-z0-9]*)+\.v\d+/g;

const androidOnly: ReadonlySet<string> = new Set([
  operations.upiGPayRegistered,
  operations.walletsCredInstalled,
]);
const iosOnly: ReadonlySet<string> = new Set([
  operations.externalPaymentsSubmit,
  operations.walletsPayWithCred,
]);

function sourceFiles(directory: string, extensions: Set<string>): string[] {
  return readdirSync(directory).flatMap((entry) => {
    const absolutePath = path.join(directory, entry);
    if (statSync(absolutePath).isDirectory()) {
      if (entry === '__tests__') return [];
      return sourceFiles(absolutePath, extensions);
    }
    return extensions.has(path.extname(entry)) ? [absolutePath] : [];
  });
}

function nativeOperations(
  directory: string,
  extensions: Set<string>
): string[] {
  const found = new Set<string>();
  for (const file of sourceFiles(directory, extensions)) {
    const source = readFileSync(file, 'utf8');
    for (const operation of source.match(versionedOperationPattern) ?? []) {
      found.add(operation);
    }
  }
  return [...found].sort();
}

describe('versioned operation manifest', () => {
  const publicOperations = Object.values(operations);

  test('contains no duplicate TypeScript operation names', () => {
    expect(new Set(publicOperations).size).toBe(publicOperations.length);
  });

  test('matches the Android handlers and explicit platform exclusions', () => {
    const expected = publicOperations
      .filter((operation) => !iosOnly.has(operation))
      .sort();
    const actual = nativeOperations(
      path.join(repositoryRoot, 'android', 'src', 'main'),
      new Set(['.kt'])
    );

    expect(actual).toEqual(expected);
  });

  test('matches the iOS handlers and explicit platform exclusions', () => {
    const expected = publicOperations
      .filter((operation) => !androidOnly.has(operation))
      .sort();
    const actual = nativeOperations(
      path.join(repositoryRoot, 'ios'),
      new Set(['.h', '.m', '.mm'])
    );

    expect(actual).toEqual(expected);
  });
});
