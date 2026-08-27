import type {
  JsonObject,
  JsonValue,
  PaymentRequest,
  PaymentSuccess,
} from '../types';
import { assertJsonObjectInput, invalidArgument } from './json';
import {
  readOptionalString,
  readRequiredObject,
  readRequiredString,
  requireJsonObject,
} from './response';

const publicPaymentDataKeys = new Set([
  'amount',
  'bank',
  'code',
  'currency',
  'errorcode',
  'flow',
  'international',
  'issuer',
  'metadata',
  'method',
  'network',
  'orderid',
  'paymentid',
  'razorpayorderid',
  'razorpaypaymentid',
  'reason',
  'recurring',
  'source',
  'sdkcode',
  'status',
  'wallet',
]);

const publicPaymentContainerKeys = new Set(['card', 'metadata']);
const publicPaymentMixedKeys = new Set(['attempts']);

export function serializePaymentRequest(request: PaymentRequest): JsonObject {
  const input = assertJsonObjectInput(request, 'payment request');
  assertAmount(input.amount);
  assertCurrency(input.currency);
  assertNonEmptyString(input.orderId, 'orderId');
  assertOptionalPaymentFields(input);
  assertPaymentMethod(input);

  const payload: JsonObject = {
    ...(input.nativeOptions === undefined
      ? {}
      : assertJsonObjectInput(input.nativeOptions, 'nativeOptions')),
  };
  payload.amount = String(input.amount);
  payload.currency = input.currency!;
  payload.order_id = input.orderId!;
  if (input.method) payload.method = input.method;
  if (input.contact) payload.contact = input.contact;
  if (input.email) payload.email = input.email;
  if (input.customerId) payload.customer_id = input.customerId;
  if (input.recurring !== undefined) payload.recurring = input.recurring;
  if (input.notes) payload.notes = input.notes;
  if (input.bank) payload.bank = input.bank;
  if (input.wallet) payload.wallet = input.wallet;
  if (input.flow) payload['_[flow]'] = input.flow;
  if (input.upiAppPackageName) {
    payload.upi_app_package_name = input.upiAppPackageName;
  }
  if (input.vpa) payload.vpa = input.vpa;
  if (input.emiDuration !== undefined) {
    payload.emi_duration = String(input.emiDuration);
  }
  if (input.card) {
    const card = input.card as JsonObject;
    payload['card[number]'] = card.number!;
    payload['card[expiry_month]'] = card.expiryMonth!;
    payload['card[expiry_year]'] = card.expiryYear!;
    if (card.name) payload['card[name]'] = card.name;
    if (card.cvv) payload['card[cvv]'] = card.cvv;
  }
  return payload;
}

export function filterPublicCallbackData(data: JsonObject): JsonObject {
  return allowlistedObject(data);
}

export function decodePaymentSuccessEnvelope(value: unknown): PaymentSuccess {
  return decodePaymentSuccess(value, (data) => filterPublicCallbackData(data));
}

/** Decodes data that Android has already passed through PaymentEnvelope. */
export function decodeAndroidPaymentSuccessEnvelope(
  value: unknown
): PaymentSuccess {
  return decodePaymentSuccess(value, (data) => data);
}

function decodePaymentSuccess(
  value: unknown,
  decodeData: (data: JsonObject) => JsonObject
): PaymentSuccess {
  const callback = requireJsonObject(value, 'payment success');
  const paymentId = readRequiredString(
    callback,
    'paymentId',
    'payment success'
  );
  const orderId = readOptionalString(callback, 'orderId', 'payment success');
  const signature = readOptionalString(
    callback,
    'signature',
    'payment success'
  );
  const data = readRequiredObject(callback, 'data', 'payment success');

  return {
    razorpayPaymentId: paymentId,
    ...(orderId === undefined ? {} : { razorpayOrderId: orderId }),
    ...(signature === undefined ? {} : { razorpaySignature: signature }),
    data: decodeData(data),
  };
}

function allowlistedObject(data: JsonObject): JsonObject {
  const filtered: JsonObject = {};
  for (const [key, value] of Object.entries(data)) {
    const canonical = canonicalKey(key);
    const safeValue = publicPaymentContainerKeys.has(canonical)
      ? allowlistedContainerValue(value)
      : publicPaymentMixedKeys.has(canonical)
        ? allowlistedMixedValue(value)
        : publicPaymentDataKeys.has(canonical)
          ? allowlistedScalarValue(value)
          : undefined;
    if (safeValue !== undefined) filtered[key] = safeValue;
  }
  return filtered;
}

function allowlistedContainerValue(value: JsonValue): JsonValue | undefined {
  if (Array.isArray(value)) {
    return value.flatMap((entry) => {
      const safeEntry = allowlistedContainerValue(entry);
      return safeEntry === undefined ? [] : [safeEntry];
    });
  }
  if (value !== null && typeof value === 'object') {
    return allowlistedObject(value);
  }
  return undefined;
}

function allowlistedMixedValue(value: JsonValue): JsonValue | undefined {
  return allowlistedScalarValue(value) ?? allowlistedContainerValue(value);
}

function allowlistedScalarValue(value: JsonValue): JsonValue | undefined {
  return value === null ||
    typeof value === 'boolean' ||
    typeof value === 'number' ||
    typeof value === 'string'
    ? value
    : undefined;
}

function canonicalKey(key: string): string {
  return key.toLowerCase().replace(/[^a-z0-9]/g, '');
}

function assertAmount(value: JsonValue | undefined): void {
  const validNumber =
    typeof value === 'number' &&
    Number.isFinite(value) &&
    Number.isInteger(value) &&
    value > 0;
  const validString =
    typeof value === 'string' &&
    /^[0-9]+$/.test(value) &&
    Number.isFinite(Number(value)) &&
    Number(value) > 0;
  if (!validNumber && !validString) {
    throw invalidArgument(
      'amount must be a positive integer in currency subunits.'
    );
  }
}

function assertCurrency(value: JsonValue | undefined): void {
  if (typeof value !== 'string' || !/^[A-Z]{3}$/.test(value)) {
    throw invalidArgument('currency must be a three-letter uppercase code.');
  }
}

function assertNonEmptyString(
  value: JsonValue | undefined,
  field: string
): void {
  if (typeof value !== 'string' || value.trim().length === 0) {
    throw invalidArgument(`${field} must not be empty.`);
  }
}

function assertOptionalPaymentFields(request: JsonObject): void {
  for (const field of [
    'bank',
    'contact',
    'customerId',
    'email',
    'upiAppPackageName',
    'vpa',
    'wallet',
  ]) {
    if (request[field] !== undefined)
      assertNonEmptyString(request[field], field);
  }
  if (
    request.recurring !== undefined &&
    typeof request.recurring !== 'boolean'
  ) {
    throw invalidArgument('recurring must be a boolean.');
  }
  if (request.notes !== undefined) {
    const notes = assertJsonObjectInput(request.notes, 'notes');
    for (const value of Object.values(notes)) {
      if (typeof value !== 'string') {
        throw invalidArgument('notes values must be strings.');
      }
    }
  }
}

function assertPaymentMethod(request: JsonObject): void {
  const method = request.method;
  if (
    method !== undefined &&
    (typeof method !== 'string' ||
      !['card', 'emi', 'netbanking', 'upi', 'wallet'].includes(method))
  ) {
    throw invalidArgument('method is not supported.');
  }

  const instrumentFields = [
    'bank',
    'card',
    'emiDuration',
    'flow',
    'upiAppPackageName',
    'vpa',
    'wallet',
  ];
  if (method === undefined) {
    if (instrumentFields.some((field) => request[field] !== undefined)) {
      throw invalidArgument(
        'method is required when typed instrument fields are present.'
      );
    }
    return;
  }

  if (method === 'card' || method === 'emi') {
    assertCard(request.card);
    assertAbsent(request, [
      'bank',
      'flow',
      'upiAppPackageName',
      'vpa',
      'wallet',
    ]);
    if (method === 'emi')
      assertPositiveInteger(request.emiDuration, 'emiDuration');
    else assertAbsent(request, ['emiDuration']);
    return;
  }
  if (method === 'netbanking') {
    assertNonEmptyString(request.bank, 'bank');
    assertAbsent(request, [
      'card',
      'emiDuration',
      'flow',
      'upiAppPackageName',
      'vpa',
      'wallet',
    ]);
    return;
  }
  if (method === 'wallet') {
    assertNonEmptyString(request.wallet, 'wallet');
    assertAbsent(request, [
      'bank',
      'card',
      'emiDuration',
      'flow',
      'upiAppPackageName',
      'vpa',
    ]);
    return;
  }

  assertAbsent(request, ['bank', 'card', 'emiDuration', 'wallet']);
  if (request.flow !== 'collect' && request.flow !== 'intent') {
    throw invalidArgument('UPI flow must be collect or intent.');
  }
  if (request.flow === 'collect') {
    assertNonEmptyString(request.vpa, 'vpa');
    assertAbsent(request, ['upiAppPackageName']);
  } else {
    assertNonEmptyString(request.upiAppPackageName, 'upiAppPackageName');
    assertAbsent(request, ['vpa']);
  }
}

function assertCard(value: JsonValue | undefined): void {
  const card = assertJsonObjectInput(value, 'card');
  assertMatchingString(card.number, 'card.number', /^[0-9]{12,19}$/);
  assertMatchingString(
    card.expiryMonth,
    'card.expiryMonth',
    /^(0[1-9]|1[0-2])$/
  );
  assertMatchingString(
    card.expiryYear,
    'card.expiryYear',
    /^(?:[0-9]{2}|[0-9]{4})$/
  );
  assertMatchingString(card.cvv, 'card.cvv', /^[0-9]{3,4}$/);
  if (card.name !== undefined) assertNonEmptyString(card.name, 'card.name');
}

function assertMatchingString(
  value: JsonValue | undefined,
  field: string,
  pattern: RegExp
): void {
  if (typeof value !== 'string' || !pattern.test(value)) {
    throw invalidArgument(`${field} is invalid.`);
  }
}

function assertPositiveInteger(
  value: JsonValue | undefined,
  field: string
): void {
  const valid =
    (typeof value === 'number' && Number.isInteger(value) && value > 0) ||
    (typeof value === 'string' && /^[0-9]+$/.test(value) && Number(value) > 0);
  if (!valid) throw invalidArgument(`${field} must be a positive integer.`);
}

function assertAbsent(request: JsonObject, fields: string[]): void {
  const present = fields.find((field) => request[field] !== undefined);
  if (present) throw invalidArgument(`${present} is incompatible with method.`);
}
