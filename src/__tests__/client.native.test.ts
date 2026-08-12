import { beforeEach, describe, expect, test, vi } from 'vitest';

const { nativeInvoke } = vi.hoisted(() => ({
  nativeInvoke: vi.fn(),
}));

vi.mock('react-native', () => ({
  TurboModuleRegistry: {
    getEnforcing: () => ({ invoke: nativeInvoke }),
  },
}));

import { createRazorpayCustomUI } from '../client/index.android';

function lastPayload(): unknown {
  const calls = nativeInvoke.mock.calls;
  const payloadJson = calls[calls.length - 1]?.[1];
  return JSON.parse(String(payloadJson));
}

describe('native client transport mapping', () => {
  beforeEach(() => {
    nativeInvoke.mockReset();
    nativeInvoke.mockResolvedValue('{}');
  });

  test('maps every non-interactive v1 operation', async () => {
    const client = createRazorpayCustomUI({ keyId: 'rzp_test_123' });

    nativeInvoke.mockResolvedValueOnce('{"android":"3.10.15","ios":null}');
    await client.sdk.getVersions();
    expect(nativeInvoke).toHaveBeenLastCalledWith('sdk.getVersions.v1', '{}');

    await client.paymentMethods.get({
      currency: 'INR',
      nativeOptions: { currency: 'USD', experimental_flag: true },
    });
    expect(nativeInvoke).toHaveBeenLastCalledWith(
      'paymentMethods.get.v1',
      expect.any(String)
    );
    expect(lastPayload()).toEqual({
      currency: 'INR',
      experimental_flag: true,
      keyId: 'rzp_test_123',
    });

    nativeInvoke.mockResolvedValueOnce('[]');
    await client.upi.getApps({ recurring: true });
    expect(nativeInvoke).toHaveBeenLastCalledWith(
      'upi.getApps.v1',
      expect.any(String)
    );
    expect(lastPayload()).toEqual({ keyId: 'rzp_test_123', recurring: true });

    await client.cards.validate('4111111111111111');
    expect(nativeInvoke).toHaveBeenLastCalledWith(
      'cards.validate.v1',
      expect.any(String)
    );
    expect(lastPayload()).toEqual({
      cardNumber: '4111111111111111',
      keyId: 'rzp_test_123',
    });
  });

  test('maps payment submission and decodes its Android callback', async () => {
    nativeInvoke.mockResolvedValueOnce(
      JSON.stringify({
        data: { source: 'android' },
        orderId: 'order_123',
        paymentId: 'pay_123',
        signature: 'signature',
      })
    );
    const client = createRazorpayCustomUI({ keyId: 'rzp_test_123' });

    await expect(
      client.payments.submit({
        amount: 12500,
        currency: 'INR',
        orderId: 'order_123',
        method: 'upi',
      })
    ).resolves.toMatchObject({
      data: { source: 'android' },
      razorpayOrderId: 'order_123',
      razorpayPaymentId: 'pay_123',
      razorpaySignature: 'signature',
    });
    expect(nativeInvoke).toHaveBeenLastCalledWith(
      'payments.submit.v1',
      expect.any(String)
    );
    expect(lastPayload()).toEqual({
      keyId: 'rzp_test_123',
      options: {
        amount: '12500',
        currency: 'INR',
        method: 'upi',
        order_id: 'order_123',
      },
    });
  });
});
