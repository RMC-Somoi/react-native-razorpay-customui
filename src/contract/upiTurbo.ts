import type {
  JsonObject,
  UpiTurboDataResult,
  UpiTurboInitializeRequest,
  UpiTurboSuccess,
  UpiTurboUpdateSessionRequest,
} from '../types';
import { invalidResponse, requireJsonObject } from './response';
import { assertJsonObjectInput, invalidArgument } from './json';

const identityFields = new Set([
  'customerId',
  'customerMobile',
  'displayName',
  'mandateId',
  'mobileNumber',
  'orderId',
  'sessionToken',
  'umn',
]);

const objectFields = [
  'account',
  'autopayUi',
  'bankAccount',
  'card',
  'mandate',
  'requestBody',
] as const;

export function serializeUpiTurboInitializeRequest(
  request: UpiTurboInitializeRequest
): JsonObject {
  const payload = assertJsonObjectInput(
    request,
    'UPI Turbo initialize request'
  );
  assertNonEmpty(payload.sessionToken, 'sessionToken');
  assertIdentityFields(payload);
  assertOptionalString(payload, 'color');
  if (
    payload.feeBearer !== undefined &&
    typeof payload.feeBearer !== 'boolean'
  ) {
    throw invalidArgument('feeBearer must be a boolean.');
  }
  return payload;
}

export function serializeUpiTurboSuccessRequest(
  request: UpiTurboUpdateSessionRequest
): JsonObject {
  const payload = assertJsonObjectInput(request, 'UPI Turbo request');
  assertNonEmpty(payload.sessionToken, 'sessionToken');
  return payload;
}

const accountActions = new Set([
  'getLinked',
  'getLinkedBank',
  'link',
  'linkWithUi',
  'manage',
  'prefetch',
  'prefetchWithUi',
  'delink',
]);
const pinActions = new Set(['setWithUi', 'reset', 'change']);
const tpvActions = new Set(['configure', 'link', 'linkWithUi']);
const mandateActions = new Set(['create', 'get', 'list', 'update', 'manage']);

export function serializeUpiTurboAccountsRequest(request: unknown): JsonObject {
  const payload = serializeActionRequest(request, accountActions);
  if (payload.action === 'link' || payload.action === 'delink') {
    assertRequiredObject(payload, 'account');
  }
  return payload;
}

export function serializeUpiTurboPinRequest(request: unknown): JsonObject {
  const payload = serializeActionRequest(request, pinActions);
  assertRequiredObject(payload, 'account');
  return payload;
}

export function serializeUpiTurboTpvRequest(request: unknown): JsonObject {
  const payload = serializeActionRequest(request, tpvActions);
  assertRequiredObject(payload, 'bankAccount');
  return payload;
}

export function serializeUpiTurboMandatesRequest(request: unknown): JsonObject {
  const payload = serializeActionRequest(request, mandateActions);
  if (payload.action === 'create') {
    assertRequiredObject(payload, 'requestBody');
  }
  return payload;
}

function serializeActionRequest(
  request: unknown,
  allowedActions: ReadonlySet<string>
): JsonObject {
  const payload = assertJsonObjectInput(request, 'UPI Turbo action request');
  const action = payload.action;
  if (typeof action !== 'string' || !allowedActions.has(action)) {
    throw invalidArgument('UPI Turbo action is not supported.');
  }
  assertIdentityFields(payload);
  assertKnownObjectFields(payload);
  return payload;
}

export function serializeUpiTurboObjectRequest(
  request: unknown,
  field: string
): JsonObject {
  const payload = assertJsonObjectInput(request, `UPI Turbo ${field} request`);
  assertJsonObjectInput(payload[field], field);
  assertIdentityFields(payload);
  assertKnownObjectFields(payload);
  return payload;
}

export function decodeUpiTurboSuccessObject(value: unknown): UpiTurboSuccess {
  const response = requireJsonObject(value, 'UPI Turbo success');
  if (response.success !== true) {
    throw invalidResponse('UPI Turbo success');
  }
  return { success: true };
}

export function decodeUpiTurboDataObject(value: unknown): UpiTurboDataResult {
  const response = requireJsonObject(value, 'UPI Turbo data');
  return { data: requireJsonObject(response.data, 'UPI Turbo data') };
}

function assertNonEmpty(value: unknown, field: string): void {
  if (typeof value !== 'string' || value.trim().length === 0) {
    throw invalidArgument(`${field} must not be empty.`);
  }
}

function assertOptionalString(payload: JsonObject, field: string): void {
  if (payload[field] !== undefined) {
    assertNonEmpty(payload[field], field);
  }
}

function assertRequiredObject(payload: JsonObject, field: string): void {
  assertJsonObjectInput(payload[field], field);
}

function assertKnownObjectFields(payload: JsonObject): void {
  for (const field of objectFields) {
    if (payload[field] !== undefined) {
      assertJsonObjectInput(payload[field], field);
    }
  }
}

function assertIdentityFields(payload: JsonObject): void {
  for (const [key, value] of Object.entries(payload)) {
    if (identityFields.has(key) || key.endsWith('Id')) {
      assertNonEmpty(value, key);
    }
  }
}
