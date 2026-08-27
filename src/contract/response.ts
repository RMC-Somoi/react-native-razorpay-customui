import type { JsonObject, JsonValue } from '../types';
import { RazorpayCustomUIError } from '../types';

export type ResponseDecoder<T> = (value: unknown) => T;

export function decodeJson<T>(
  json: string,
  operation: string,
  decoder: ResponseDecoder<T>
): T {
  let value: unknown;
  try {
    value = JSON.parse(json);
  } catch {
    throw new RazorpayCustomUIError(
      'E_SDK',
      `Razorpay returned invalid JSON for ${operation}.`
    );
  }
  return decoder(value);
}

export function invalidResponse(responseName: string): RazorpayCustomUIError {
  return new RazorpayCustomUIError(
    'E_SDK',
    `Razorpay returned an invalid ${responseName} response.`
  );
}

export function requireJsonObject(
  value: unknown,
  responseName: string
): JsonObject {
  if (value === null || typeof value !== 'object' || Array.isArray(value)) {
    throw invalidResponse(responseName);
  }
  const object: JsonObject = {};
  for (const [key, entry] of Object.entries(value)) {
    object[key] = readJsonValue(entry, responseName);
  }
  return object;
}

function readJsonValue(value: unknown, responseName: string): JsonValue {
  if (
    value === null ||
    typeof value === 'boolean' ||
    typeof value === 'string' ||
    (typeof value === 'number' && Number.isFinite(value))
  ) {
    return value;
  }
  if (Array.isArray(value)) {
    return value.map((entry) => readJsonValue(entry, responseName));
  }
  return requireJsonObject(value, responseName);
}

export function readRequiredObject(
  object: JsonObject,
  field: string,
  responseName: string
): JsonObject {
  return requireJsonObject(object[field], responseName);
}

export function readRequiredString(
  object: JsonObject,
  field: string,
  responseName: string
): string {
  const value = object[field];
  if (typeof value !== 'string' || value.trim().length === 0) {
    throw invalidResponse(responseName);
  }
  return value;
}

export function readOptionalString(
  object: JsonObject,
  field: string,
  responseName: string
): string | undefined {
  const value = object[field];
  if (value === undefined) return undefined;
  if (typeof value !== 'string' || value.trim().length === 0) {
    throw invalidResponse(responseName);
  }
  return value;
}
