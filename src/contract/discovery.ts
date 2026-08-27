import type {
  JsonObject,
  PaymentMethods,
  PaymentMethodsOptions,
} from '../types';
import { assertJsonObjectInput, invalidArgument } from './json';
import { invalidResponse, requireJsonObject } from './response';

export function serializePaymentMethodsOptions(
  options: PaymentMethodsOptions
): JsonObject {
  const input = assertJsonObjectInput(options, 'payment method options');
  const payload =
    input.nativeOptions === undefined
      ? {}
      : assertJsonObjectInput(input.nativeOptions, 'nativeOptions');

  if (input.currency !== undefined) {
    if (
      typeof input.currency !== 'string' ||
      !/^[A-Z]{3}$/.test(input.currency)
    ) {
      throw invalidArgument('currency must be a three-letter uppercase code.');
    }
    payload.currency = input.currency;
  }
  if (input.recurring !== undefined) {
    if (typeof input.recurring !== 'boolean') {
      throw invalidArgument('recurring must be a boolean.');
    }
    payload.recurring = input.recurring;
  }
  return payload;
}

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
