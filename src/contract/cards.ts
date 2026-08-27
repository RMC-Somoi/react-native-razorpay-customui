import type {
  CardOtpActionResult,
  CardOtpEligibility,
  CardOtpSubmitRequest,
  CardValidation,
  JsonObject,
} from '../types';
import { RazorpayCustomUIError } from '../types';
import { invalidResponse, requireJsonObject } from './response';

export function decodeCardValidationObject(value: unknown): CardValidation {
  const response = requireJsonObject(value, 'card validation');
  if (typeof response.isValid !== 'boolean') {
    throw invalidResponse('card validation');
  }

  const network = response.network;
  if (
    network !== undefined &&
    (typeof network !== 'string' || network.trim().length === 0)
  ) {
    throw invalidResponse('card validation');
  }

  const expectedLength = response.expectedLength;
  if (
    expectedLength !== undefined &&
    (typeof expectedLength !== 'number' ||
      !Number.isInteger(expectedLength) ||
      expectedLength <= 0)
  ) {
    throw invalidResponse('card validation');
  }

  return {
    isValid: response.isValid,
    ...(typeof network === 'string' ? { network } : {}),
    ...(typeof expectedLength === 'number' ? { expectedLength } : {}),
  };
}

export function serializeCardOtpSubmitRequest(
  request: CardOtpSubmitRequest
): JsonObject {
  if (
    request === null ||
    typeof request !== 'object' ||
    typeof request.otp !== 'string' ||
    request.otp.trim().length === 0
  ) {
    throw new RazorpayCustomUIError(
      'E_INVALID_ARGUMENT',
      'otp must not be empty.'
    );
  }

  return { otp: request.otp };
}

export function decodeCardOtpEligibilityFromBoolean(
  value: unknown,
  field: string
): CardOtpEligibility {
  return { isEligible: readBooleanField(value, field, 'card OTP eligibility') };
}

export function decodeCardOtpActionFromBoolean(
  value: unknown,
  field: string,
  context: string
): CardOtpActionResult {
  return { success: readBooleanField(value, field, context) };
}

export function decodeCardOtpSubmitFromAndroid(
  value: unknown
): CardOtpActionResult {
  return {
    success: !readBooleanField(value, 'onOtpSubmitError', 'card OTP submit'),
  };
}

function readBooleanField(
  value: unknown,
  field: string,
  context: string
): boolean {
  const response = requireJsonObject(value, context);
  if (typeof response[field] !== 'boolean') {
    throw invalidResponse(context);
  }

  return response[field];
}
