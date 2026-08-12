import type {
  JsonObject,
  PaymentRequest,
  RazorpayCustomUIErrorCode,
} from '../types';
import { RazorpayCustomUIError } from '../types';

type NativeErrorShape = {
  code?: string;
  message?: string;
  details?: JsonObject | null;
  /** React Native exposes Promise rejection metadata under this key. */
  userInfo?: JsonObject | null;
};

export const operations = {
  sdkVersions: 'sdk.getVersions.v1',
  paymentMethodsGet: 'paymentMethods.get.v1',
  upiAppsGet: 'upi.getApps.v1',
  cardsValidate: 'cards.validate.v1',
  paymentsSubmit: 'payments.submit.v1',
} as const;

export function assertNonEmpty(value: string, field: string): void {
  if (value.trim().length === 0) {
    throw new RazorpayCustomUIError(
      'E_INVALID_ARGUMENT',
      `${field} must not be empty.`
    );
  }
}

export function serializePaymentRequest(request: PaymentRequest): JsonObject {
  assertNonEmpty(String(request.amount), 'amount');
  assertNonEmpty(request.currency, 'currency');
  assertNonEmpty(request.orderId, 'orderId');

  const payload: JsonObject = { ...request.nativeOptions };
  payload.amount = String(request.amount);
  payload.currency = request.currency;
  payload.order_id = request.orderId;
  if (request.method) payload.method = request.method;
  if (request.contact) payload.contact = request.contact;
  if (request.email) payload.email = request.email;
  if (request.customerId) payload.customer_id = request.customerId;
  if (request.recurring !== undefined) payload.recurring = request.recurring;
  if (request.notes) payload.notes = request.notes;
  return payload;
}

export function parseJson<T>(json: string, operation: string): T {
  try {
    return JSON.parse(json) as T;
  } catch (cause) {
    throw new RazorpayCustomUIError(
      'E_SDK',
      `Razorpay returned invalid JSON for ${operation}.`,
      { cause: cause instanceof Error ? cause.message : String(cause) }
    );
  }
}

export function toRazorpayCustomUIError(error: unknown): RazorpayCustomUIError {
  if (error instanceof RazorpayCustomUIError) return error;
  const native = error as NativeErrorShape | null;
  const code = isKnownErrorCode(native?.code) ? native.code : 'E_SDK';
  return new RazorpayCustomUIError(
    code,
    native?.message || 'Razorpay could not complete the operation.',
    native?.details ?? native?.userInfo ?? undefined
  );
}

function isKnownErrorCode(
  code: string | undefined
): code is RazorpayCustomUIErrorCode {
  return (
    code === 'E_BUSY' ||
    code === 'E_CANCELLED' ||
    code === 'E_INVALID_ARGUMENT' ||
    code === 'E_NOT_IMPLEMENTED' ||
    code === 'E_PAYMENT_FAILED' ||
    code === 'E_SDK' ||
    code === 'E_UNAVAILABLE'
  );
}
