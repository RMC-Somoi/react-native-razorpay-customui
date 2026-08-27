import type { UpiGPayRegistration, UpiVpaValidation } from '../types';
import { invalidResponse, requireJsonObject } from './response';

export function decodeUpiVpaValidationObject(value: unknown): UpiVpaValidation {
  const response = requireJsonObject(value, 'UPI VPA validation');
  if (typeof response.isValid !== 'boolean') {
    throw invalidResponse('UPI VPA validation');
  }
  return {
    data: requireJsonObject(response.data, 'UPI VPA validation'),
    isValid: response.isValid,
  };
}

/** Android emits an already-redacted VPA validation envelope. */
export function decodeAndroidUpiVpaValidationObject(
  value: unknown
): UpiVpaValidation {
  const result = decodeUpiVpaValidationObject(value);
  if (
    Object.keys(result.data).length !== 1 ||
    result.data.success !== result.isValid
  ) {
    throw invalidResponse('UPI VPA validation');
  }
  return result;
}

export function decodeUpiGPayRegistrationObject(
  value: unknown
): UpiGPayRegistration {
  const response = requireJsonObject(value, 'GPay registration');
  if (typeof response.isRegistered !== 'boolean') {
    throw invalidResponse('GPay registration');
  }
  return { isRegistered: response.isRegistered };
}
