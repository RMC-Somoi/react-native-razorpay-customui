import type { JsonObject, JsonValue } from '../types';
import { RazorpayCustomUIError } from '../types';

export function serializeJsonOptionsRequest(options: JsonObject): {
  options: JsonObject;
} {
  return { options: assertJsonObjectInput(options, 'options') };
}

export function assertJsonObjectInput(
  value: unknown,
  field: string
): JsonObject {
  try {
    const copied = copyJsonValue(value, field, new WeakSet());
    if (
      copied === null ||
      typeof copied !== 'object' ||
      Array.isArray(copied)
    ) {
      throw invalidArgument(`${field} must be a JSON object.`);
    }
    return copied;
  } catch (error) {
    if (error instanceof RazorpayCustomUIError) throw error;
    throw invalidArgument(`${field} must be a plain JSON object.`);
  }
}

export function assertJsonValueInput(
  value: unknown,
  field: string
): asserts value is JsonValue {
  copyJsonValue(value, field, new WeakSet());
}

function copyJsonValue(
  value: unknown,
  field: string,
  ancestors: WeakSet<object>
): JsonValue {
  if (typeof value === 'number' && !Number.isFinite(value)) {
    throw invalidArgument(`${field} must be a finite JSON number.`);
  }
  if (
    value === undefined ||
    typeof value === 'bigint' ||
    typeof value === 'function' ||
    typeof value === 'symbol'
  ) {
    throw invalidArgument(`${field} must be JSON serializable.`);
  }
  if (
    value === null ||
    typeof value === 'boolean' ||
    typeof value === 'number' ||
    typeof value === 'string'
  ) {
    return value;
  }
  if (Array.isArray(value)) {
    if (ancestors.has(value)) {
      throw invalidArgument(`${field} must not contain a circular reference.`);
    }
    ancestors.add(value);
    const copied: JsonValue[] = [];
    for (let index = 0; index < value.length; index += 1) {
      const descriptor = Object.getOwnPropertyDescriptor(value, String(index));
      if (!descriptor || !('value' in descriptor)) {
        throw invalidArgument(`${field}[${index}] must be a JSON value.`);
      }
      copied.push(
        copyJsonValue(descriptor.value, `${field}[${index}]`, ancestors)
      );
    }
    ancestors.delete(value);
    return copied;
  }
  if (typeof value === 'object') {
    const prototype = Object.getPrototypeOf(value);
    if (prototype !== Object.prototype && prototype !== null) {
      throw invalidArgument(`${field} must be a plain JSON object.`);
    }
    if (ancestors.has(value)) {
      throw invalidArgument(`${field} must not contain a circular reference.`);
    }
    ancestors.add(value);
    const copied: JsonObject = {};
    for (const key of Object.keys(value)) {
      const descriptor = Object.getOwnPropertyDescriptor(value, key);
      if (!descriptor || !('value' in descriptor)) {
        throw invalidArgument(`${field}.${key} must be a JSON value.`);
      }
      copied[key] = copyJsonValue(
        descriptor.value,
        `${field}.${key}`,
        ancestors
      );
    }
    ancestors.delete(value);
    return copied;
  }
  throw invalidArgument(`${field} must be JSON serializable.`);
}

export function assertNoServerSecretKeys(value: unknown): void {
  if (Array.isArray(value)) {
    for (const entry of value) assertNoServerSecretKeys(entry);
    return;
  }
  if (value === null || typeof value !== 'object') return;

  for (const [key, entry] of Object.entries(value)) {
    if (isServerSecretKey(canonicalKey(key))) {
      throw invalidArgument('Request contains a server-only credential field.');
    }
    assertNoServerSecretKeys(entry);
  }
}

function canonicalKey(key: string): string {
  return key.toLowerCase().replace(/[^a-z0-9]/g, '');
}

function isServerSecretKey(key: string): boolean {
  return key.endsWith('keysecret') || key.endsWith('secretkey');
}

export function invalidArgument(message: string): RazorpayCustomUIError {
  return new RazorpayCustomUIError('E_INVALID_ARGUMENT', message);
}
