import type { JsonObject, PaymentSuccess } from '../types';
import { RazorpayCustomUIError } from '../types';
import { operations, parseJson } from './index';

type AndroidPaymentCallback = {
  paymentId?: string;
  orderId?: string;
  signature?: string;
  data?: JsonObject;
};

/** Decodes the envelope built from Android's PaymentData accessors. */
export function decodePaymentSuccess(json: string): PaymentSuccess {
  const callback = parseJson<AndroidPaymentCallback | null>(
    json,
    operations.paymentsSubmit
  );
  if (
    callback === null ||
    typeof callback !== 'object' ||
    Array.isArray(callback) ||
    typeof callback.paymentId !== 'string' ||
    callback.paymentId.length === 0
  ) {
    throw new RazorpayCustomUIError(
      'E_SDK',
      'Razorpay returned a success response without a payment id.'
    );
  }

  return {
    razorpayPaymentId: callback.paymentId,
    ...(callback.orderId ? { razorpayOrderId: callback.orderId } : {}),
    ...(callback.signature ? { razorpaySignature: callback.signature } : {}),
    data: callback.data ?? {},
  };
}
