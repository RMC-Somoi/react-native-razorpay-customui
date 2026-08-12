import { describe, expect, test } from 'vitest';

import {
  operations,
  serializePaymentRequest,
  toRazorpayCustomUIError,
} from '../contract/index';
import { RazorpayCustomUIError } from '../types';

describe('public/native contract', () => {
  test('uses versioned operation names', () => {
    expect(operations).toEqual({
      cardsValidate: 'cards.validate.v1',
      paymentMethodsGet: 'paymentMethods.get.v1',
      paymentsSubmit: 'payments.submit.v1',
      sdkVersions: 'sdk.getVersions.v1',
      upiAppsGet: 'upi.getApps.v1',
    });
  });

  test('maps typed payment fields and preserves forward-compatible options', () => {
    expect(
      serializePaymentRequest({
        amount: 12500,
        currency: 'INR',
        orderId: 'order_123',
        method: 'upi',
        nativeOptions: { experimental_flag: true, currency: 'USD' },
      })
    ).toEqual({
      amount: '12500',
      currency: 'INR',
      experimental_flag: true,
      method: 'upi',
      order_id: 'order_123',
    });
  });

  test('rejects an incomplete payment request before native code', () => {
    expect(() =>
      serializePaymentRequest({ amount: 1, currency: '', orderId: 'order_123' })
    ).toThrow(RazorpayCustomUIError);
  });

  test('converts unknown native errors to the public error type', () => {
    expect(
      toRazorpayCustomUIError({
        message: 'failure',
        userInfo: { reason: 'redacted native failure' },
      })
    ).toMatchObject({
      code: 'E_SDK',
      details: { reason: 'redacted native failure' },
      message: 'failure',
    });
  });
});
