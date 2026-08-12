import { describe, expect, test } from 'vitest';

import { decodePaymentSuccess } from '../contract/ios';

describe('iOS callback contract', () => {
  test('decodes the separate callback id and response dictionary', () => {
    expect(
      decodePaymentSuccess(
        JSON.stringify({
          paymentId: 'pay_123',
          data: {
            razorpay_order_id: 'order_123',
            razorpay_signature: 'signature',
          },
        })
      )
    ).toEqual({
      data: {
        razorpay_order_id: 'order_123',
        razorpay_signature: 'signature',
      },
      razorpayOrderId: 'order_123',
      razorpayPaymentId: 'pay_123',
      razorpaySignature: 'signature',
    });
  });
});
