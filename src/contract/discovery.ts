import type { JsonObject, PaymentMethods } from '../types';
import { invalidResponse, requireJsonObject } from './response';

export function decodePaymentMethodsObject(value: unknown): PaymentMethods {
  const raw = requireJsonObject(value, 'payment methods');
  return {
    ...(readOptionalBoolean(raw, 'card') !== undefined
      ? { card: readOptionalBoolean(raw, 'card') }
      : {}),
    ...(readOptionalBooleanOrObject(raw, 'emi') !== undefined
      ? { emi: readOptionalBooleanOrObject(raw, 'emi') }
      : {}),
    ...(readOptionalStringRecord(raw, 'netbanking') !== undefined
      ? { netbanking: readOptionalStringRecord(raw, 'netbanking') }
      : {}),
    ...(readOptionalBoolean(raw, 'upi') !== undefined
      ? { upi: readOptionalBoolean(raw, 'upi') }
      : {}),
    ...(readOptionalBooleanRecord(raw, 'wallet') !== undefined
      ? { wallet: readOptionalBooleanRecord(raw, 'wallet') }
      : {}),
    raw,
  };
}

function readOptionalBoolean(
  object: JsonObject,
  field: string
): boolean | undefined {
  const value = object[field];
  if (value === undefined) return undefined;
  if (typeof value !== 'boolean') throw invalidResponse('payment methods');
  return value;
}

function readOptionalBooleanOrObject(
  object: JsonObject,
  field: string
): boolean | JsonObject | undefined {
  const value = object[field];
  if (value === undefined) return undefined;
  if (typeof value === 'boolean') return value;
  return requireJsonObject(value, 'payment methods');
}

function readOptionalStringRecord(
  object: JsonObject,
  field: string
): Record<string, string> | undefined {
  const value = object[field];
  if (value === undefined) return undefined;
  const record = requireJsonObject(value, 'payment methods');
  if (Object.values(record).some((entry) => typeof entry !== 'string')) {
    throw invalidResponse('payment methods');
  }
  return record as Record<string, string>;
}

function readOptionalBooleanRecord(
  object: JsonObject,
  field: string
): Record<string, boolean> | undefined {
  const value = object[field];
  if (value === undefined) return undefined;
  const record = requireJsonObject(value, 'payment methods');
  if (Object.values(record).some((entry) => typeof entry !== 'boolean')) {
    throw invalidResponse('payment methods');
  }
  return record as Record<string, boolean>;
}
