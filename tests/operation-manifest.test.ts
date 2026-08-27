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
const exactVersionedOperationPattern =
  /^[A-Za-z][A-Za-z0-9]*(?:\.[A-Za-z][A-Za-z0-9]*)+\.v\d+$/;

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

function stripKotlinComments(source: string): string {
  const stringOrCommentPattern =
    /("""[\s\S]*?"""|"(?:\\.|[^"\\])*"|'(?:\\.|[^'\\])*'|\/\/[^\r\n]*|\/\*[\s\S]*?\*\/)/g;
  return source.replace(stringOrCommentPattern, (match) =>
    match.startsWith('//') || match.startsWith('/*')
      ? match.replace(/[^\r\n]/g, ' ')
      : match
  );
}

function androidHandlerOperationsFromSource(
  source: string,
  sourceName: string
): string[] {
  const uncommented = stripKotlinComments(source);
  const constants = new Map<string, string>();
  const constantPattern =
    /^\s*(?:(?:internal|private|protected|public)\s+)?const\s+val\s+([A-Z][A-Z0-9_]*)\s*=\s*"([^"]+)"/gm;
  for (const match of uncommented.matchAll(constantPattern)) {
    const name = match[1]!;
    const value = match[2]!;
    if (exactVersionedOperationPattern.test(value)) constants.set(name, value);
  }

  const boundOperations: string[] = [];
  const bindingPattern = /^\s*([A-Z][A-Z0-9_]*)\s+to\s+OperationHandler\b/gm;
  for (const match of uncommented.matchAll(bindingPattern)) {
    const constantName = match[1]!;
    const operation = constants.get(constantName);
    if (operation === undefined) {
      throw new Error(
        `${sourceName} binds ${constantName} without a versioned operation constant.`
      );
    }
    boundOperations.push(operation);
  }
  return boundOperations;
}

function androidHandlerOperations(directory: string): string[] {
  return sourceFiles(directory, new Set(['.kt'])).flatMap((file) =>
    androidHandlerOperationsFromSource(
      readFileSync(file, 'utf8'),
      path.relative(repositoryRoot, file)
    )
  );
}

function duplicateValues(values: string[]): string[] {
  const seen = new Set<string>();
  const duplicates = new Set<string>();
  for (const value of values) {
    if (seen.has(value)) duplicates.add(value);
    seen.add(value);
  }
  return [...duplicates].sort();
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
    const actual = androidHandlerOperations(
      path.join(repositoryRoot, 'android', 'src', 'main')
    );

    expect(duplicateValues(actual)).toEqual([]);
    expect(actual.sort()).toEqual(expected);
  });

  test('extracts only bound Android constants and preserves duplicates', () => {
    const actual = androidHandlerOperationsFromSource(
      `
        private const val BOUND = "fixture.bound.v1"
        private const val UNUSED = "fixture.unused.v1"
        private const val COMMENTED = "fixture.commented.v1"
        val url = "https://example.test/path"
        val handlers = mapOf(
          BOUND to OperationHandler(::first),
          BOUND to OperationHandler(::duplicate),
          // COMMENTED to OperationHandler(::commented)
          /* UNUSED to OperationHandler(::blocked) */
        )
      `,
      'fixture.kt'
    );

    expect(actual).toEqual(['fixture.bound.v1', 'fixture.bound.v1']);
    expect(duplicateValues(actual)).toEqual(['fixture.bound.v1']);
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
