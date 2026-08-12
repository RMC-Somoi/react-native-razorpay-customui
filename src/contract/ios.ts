import type { JsonObject, PaymentSuccess } from '../types';
import { RazorpayCustomUIError } from '../types';
import { operations, parseJson } from './index';

type IOSPaymentCallback = {
  paymentId?: string;
  data?: JsonObject;
};

/** Decodes iOS's payment ID plus completion response dictionary. */
export function decodePaymentSuccess(json: string): PaymentSuccess {
  const callback = parseJson<IOSPaymentCallback | null>(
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

  const data = callback.data ?? {};
  const orderId = data.razorpay_order_id;
  const signature = data.razorpay_signature;
  return {
    razorpayPaymentId: callback.paymentId,
    ...(typeof orderId === 'string' ? { razorpayOrderId: orderId } : {}),
    ...(typeof signature === 'string' ? { razorpaySignature: signature } : {}),
    data,
  };
}
