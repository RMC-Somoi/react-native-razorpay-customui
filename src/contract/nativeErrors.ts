import type { JsonObject, RazorpayCustomUIErrorCode } from '../types';
import {
  RAZORPAY_CUSTOM_UI_ERROR_CODES,
  RazorpayCustomUIError,
} from '../types';
import { filterPublicCallbackData } from './payments';
import { requireJsonObject } from './response';

type NativeErrorShape = {
  code?: string;
  message?: string;
  details?: unknown;
  /** React Native exposes Promise rejection metadata under this key. */
  userInfo?: unknown;
};

/**
 * Converts errors whose native details have not crossed a platform redaction
 * boundary. This remains the safe default and is used by iOS.
 */
export function toRazorpayCustomUIError(error: unknown): RazorpayCustomUIError {
  return convertNativeError(error, filterUntrustedDetails);
}

/**
 * Android constructs the only public error-details envelope after applying
 * the native payment allowlist. Validate that envelope without filtering it a
 * second time in TypeScript.
 */
export function toAndroidRazorpayCustomUIError(
  error: unknown
): RazorpayCustomUIError {
  return convertNativeError(error, readAndroidPaymentErrorDetails);
}

function convertNativeError(
  error: unknown,
  decodeDetails: (value: unknown) => JsonObject | undefined
): RazorpayCustomUIError {
  if (error instanceof RazorpayCustomUIError) return error;
  const native = error as NativeErrorShape | null;
  const code = isKnownErrorCode(native?.code) ? native.code : 'E_SDK';
  const details = native?.details ?? native?.userInfo;
  return new RazorpayCustomUIError(
    code,
    native?.message || 'Razorpay could not complete the operation.',
    decodeDetails(details)
  );
}

function filterUntrustedDetails(value: unknown): JsonObject | undefined {
  return isJsonObject(value) ? filterPublicCallbackData(value) : undefined;
}

function readAndroidPaymentErrorDetails(
  value: unknown
): JsonObject | undefined {
  if (value === undefined || value === null) return undefined;
  try {
    const details = requireJsonObject(value, 'Android native error details');
    if (
      Object.keys(details).some((key) => key !== 'sdkCode' && key !== 'data') ||
      typeof details.sdkCode !== 'number' ||
      !Number.isFinite(details.sdkCode)
    ) {
      return undefined;
    }
    return {
      sdkCode: details.sdkCode,
      data: requireJsonObject(details.data, 'Android payment error data'),
    };
  } catch {
    return undefined;
  }
}

function isJsonObject(value: unknown): value is JsonObject {
  return value !== null && typeof value === 'object' && !Array.isArray(value);
}

function isKnownErrorCode(
  code: string | undefined
): code is RazorpayCustomUIErrorCode {
  return (
    typeof code === 'string' &&
    RAZORPAY_CUSTOM_UI_ERROR_CODES.has(code as RazorpayCustomUIErrorCode)
  );
}
