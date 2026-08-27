import type { JsonObject } from './json';

export type RazorpayCustomUIErrorCode =
  | 'E_BUSY'
  | 'E_CANCELLED'
  | 'E_INVALID_ARGUMENT'
  | 'E_INVALID_STATE'
  | 'E_NOT_IMPLEMENTED'
  | 'E_OTP_FAILED'
  | 'E_PAYMENT_FAILED'
  | 'E_SDK'
  | 'E_UNAVAILABLE';

type CompleteErrorCodeList<T extends readonly RazorpayCustomUIErrorCode[]> =
  Exclude<RazorpayCustomUIErrorCode, T[number]> extends never ? T : never;

const razorpayCustomUIErrorCodes: CompleteErrorCodeList<
  readonly [
    'E_BUSY',
    'E_CANCELLED',
    'E_INVALID_ARGUMENT',
    'E_INVALID_STATE',
    'E_NOT_IMPLEMENTED',
    'E_OTP_FAILED',
    'E_PAYMENT_FAILED',
    'E_SDK',
    'E_UNAVAILABLE',
  ]
> = [
  'E_BUSY',
  'E_CANCELLED',
  'E_INVALID_ARGUMENT',
  'E_INVALID_STATE',
  'E_NOT_IMPLEMENTED',
  'E_OTP_FAILED',
  'E_PAYMENT_FAILED',
  'E_SDK',
  'E_UNAVAILABLE',
];

export const RAZORPAY_CUSTOM_UI_ERROR_CODES: ReadonlySet<RazorpayCustomUIErrorCode> =
  new Set(razorpayCustomUIErrorCodes);

export class RazorpayCustomUIError extends Error {
  readonly code: RazorpayCustomUIErrorCode;
  readonly details?: JsonObject;

  constructor(
    code: RazorpayCustomUIErrorCode,
    message: string,
    details?: JsonObject
  ) {
    super(message);
    this.name = 'RazorpayCustomUIError';
    this.code = code;
    this.details = details;
  }
}
