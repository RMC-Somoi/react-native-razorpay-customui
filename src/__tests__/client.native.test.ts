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
import { createRazorpayCustomUI as createIOSRazorpayCustomUI } from '../client/index.ios';
import { readAndroidFixture, readIOSFixture } from './nativeFixtures';

const paymentSuccessRedactedFixture = readAndroidFixture(
  'payment-success-redacted'
);

const cardOtpCancelFixture = readIOSFixture('card-otp-cancel');
const cardOtpRedirectSuccessFixture = readIOSFixture(
  'card-otp-redirect-success'
);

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

  test('rejects an invalid factory configuration with the public error type', () => {
    expect(() => createRazorpayCustomUI(null as never)).toThrowError(
      expect.objectContaining({ code: 'E_INVALID_ARGUMENT' })
    );
    expect(() => createRazorpayCustomUI({ keyId: '  ' })).toThrowError(
      expect.objectContaining({ code: 'E_INVALID_ARGUMENT' })
    );
  });

  test('rejects SDK version JSON that does not match the active platform', async () => {
    const android = createRazorpayCustomUI({ keyId: 'rzp_test_123' });
    const ios = createIOSRazorpayCustomUI({ keyId: 'rzp_test_123' });

    nativeInvoke.mockResolvedValueOnce('{"android":42,"ios":null}');
    await expect(android.sdk.getVersions()).rejects.toMatchObject({
      code: 'E_SDK',
    });

    nativeInvoke.mockResolvedValueOnce('{"android":null,"ios":[]}');
    await expect(ios.sdk.getVersions()).rejects.toMatchObject({
      code: 'E_SDK',
    });
  });

  test('maps every non-interactive v1 operation', async () => {
    const client = createRazorpayCustomUI({ keyId: 'rzp_test_123' });

    nativeInvoke.mockResolvedValueOnce('{"android":"3.10.15","ios":null}');
    await client.sdk.getVersions();
    expect(nativeInvoke).toHaveBeenLastCalledWith('sdk.getVersions.v1', '{}');

    nativeInvoke.mockResolvedValueOnce(
      '{"card":true,"experimental_method":{"enabled":true}}'
    );
    await expect(
      client.paymentMethods.get({
        currency: 'INR',
        nativeOptions: { currency: 'USD', experimental_flag: true },
      })
    ).resolves.toEqual({
      card: true,
      raw: { card: true, experimental_method: { enabled: true } },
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

    nativeInvoke.mockResolvedValueOnce(
      '[{"appName":"PhonePe","packageName":"com.phonepe.app"}]'
    );
    await expect(client.upi.getApps({ recurring: true })).resolves.toEqual([
      {
        name: 'PhonePe',
        packageName: 'com.phonepe.app',
        raw: {
          appName: 'PhonePe',
          packageName: 'com.phonepe.app',
        },
      },
    ]);
    expect(nativeInvoke).toHaveBeenLastCalledWith(
      'upi.getApps.v1',
      expect.any(String)
    );
    expect(lastPayload()).toEqual({ keyId: 'rzp_test_123', recurring: true });

    nativeInvoke.mockResolvedValueOnce(
      '{"isValid":true,"data":{"success":true}}'
    );
    await expect(client.upi.validateVpa('customer@okaxis')).resolves.toEqual({
      data: { success: true },
      isValid: true,
    });
    expect(nativeInvoke).toHaveBeenLastCalledWith(
      'upi.validateVpa.v1',
      expect.any(String)
    );
    expect(lastPayload()).toEqual({
      keyId: 'rzp_test_123',
      vpa: 'customer@okaxis',
    });

    nativeInvoke.mockResolvedValueOnce('{"isRegistered":true}');
    await expect(
      client.upi.isUserRegisteredOnGPay('9000000000')
    ).resolves.toEqual({ isRegistered: true });
    expect(nativeInvoke).toHaveBeenLastCalledWith(
      'upi.isUserRegisteredOnGPay.v1',
      expect.any(String)
    );
    expect(lastPayload()).toEqual({
      keyId: 'rzp_test_123',
      mobileNumber: '9000000000',
    });

    nativeInvoke.mockResolvedValueOnce('{"data":{"instrument":"upi"}}');
    await expect(
      client.recommendations.get({ amount: '12500' })
    ).resolves.toEqual({ data: { instrument: 'upi' } });
    expect(nativeInvoke).toHaveBeenLastCalledWith(
      'recommendations.get.v1',
      expect.any(String)
    );
    expect(lastPayload()).toEqual({
      keyId: 'rzp_test_123',
      options: { amount: '12500' },
    });

    nativeInvoke.mockResolvedValueOnce('{"amount":"12500"}');
    await expect(
      client.subscriptions.getAmount({ subscriptionId: 'sub_123' })
    ).resolves.toEqual({ amount: '12500' });
    expect(nativeInvoke).toHaveBeenLastCalledWith(
      'subscriptions.getAmount.v1',
      expect.any(String)
    );
    expect(lastPayload()).toEqual({
      keyId: 'rzp_test_123',
      subscriptionId: 'sub_123',
    });

    nativeInvoke.mockResolvedValueOnce(
      '{"url":"https://cdn.example/hdfc.png"}'
    );
    await expect(client.assets.getBankLogo('HDFC')).resolves.toEqual({
      url: 'https://cdn.example/hdfc.png',
    });
    expect(nativeInvoke).toHaveBeenLastCalledWith(
      'assets.getBankLogo.v1',
      expect.any(String)
    );
    expect(lastPayload()).toEqual({ bankCode: 'HDFC', keyId: 'rzp_test_123' });

    nativeInvoke.mockResolvedValueOnce('{"url":null}');
    await expect(client.assets.getWalletLogo('payzapp')).resolves.toEqual({
      url: null,
    });
    expect(nativeInvoke).toHaveBeenLastCalledWith(
      'assets.getWalletLogo.v1',
      expect.any(String)
    );
    expect(lastPayload()).toEqual({
      keyId: 'rzp_test_123',
      walletName: 'payzapp',
    });

    nativeInvoke.mockResolvedValueOnce(
      '{"url":"https://cdn.example/wallet-square.png"}'
    );
    await expect(client.assets.getWalletSquareLogo('payzapp')).resolves.toEqual(
      {
        url: 'https://cdn.example/wallet-square.png',
      }
    );
    expect(nativeInvoke).toHaveBeenLastCalledWith(
      'assets.getWalletSquareLogo.v1',
      expect.any(String)
    );
    expect(lastPayload()).toEqual({
      keyId: 'rzp_test_123',
      walletName: 'payzapp',
    });

    nativeInvoke.mockResolvedValueOnce('{"isInstalled":false}');
    await expect(client.wallets.isCredInstalled()).resolves.toEqual({
      isInstalled: false,
    });
    expect(nativeInvoke).toHaveBeenLastCalledWith(
      'wallets.isCredInstalled.v1',
      '{"keyId":"rzp_test_123"}'
    );

    nativeInvoke.mockResolvedValueOnce(
      '{"isValid":true,"network":"visa","expectedLength":16}'
    );
    await expect(client.cards.validate('4111111111111111')).resolves.toEqual({
      expectedLength: 16,
      isValid: true,
      network: 'visa',
    });
    expect(nativeInvoke).toHaveBeenLastCalledWith(
      'cards.validate.v1',
      expect.any(String)
    );
    expect(lastPayload()).toEqual({
      cardNumber: '4111111111111111',
      keyId: 'rzp_test_123',
    });

    nativeInvoke.mockResolvedValueOnce('{"isNativeOtpEnabled":true}');
    await expect(
      client.cards.otp.getEligibility({
        amount: 12500,
        card: {
          cvv: '123',
          expiryMonth: '12',
          expiryYear: '30',
          number: '4111111111111111',
        },
        currency: 'INR',
        method: 'card',
        orderId: 'order_card',
      })
    ).resolves.toEqual({ isEligible: true });
    expect(nativeInvoke).toHaveBeenLastCalledWith(
      'cards.otp.checkEligibility.v1',
      expect.any(String)
    );
    expect(lastPayload()).toEqual({
      keyId: 'rzp_test_123',
      options: {
        'amount': '12500',
        'card[cvv]': '123',
        'card[expiry_month]': '12',
        'card[expiry_year]': '30',
        'card[number]': '4111111111111111',
        'currency': 'INR',
        'method': 'card',
        'order_id': 'order_card',
      },
    });

    nativeInvoke.mockResolvedValueOnce('{"otpGenerateResponse":true}');
    await expect(client.cards.otp.getData()).resolves.toEqual({
      success: true,
    });
    expect(nativeInvoke).toHaveBeenLastCalledWith(
      'cards.otp.getData.v1',
      '{"keyId":"rzp_test_123"}'
    );

    nativeInvoke.mockResolvedValueOnce('{"onOtpSubmitError":false}');
    await expect(client.cards.otp.submit({ otp: '123456' })).resolves.toEqual({
      success: true,
    });
    expect(nativeInvoke).toHaveBeenLastCalledWith(
      'cards.otp.submit.v1',
      expect.any(String)
    );
    expect(lastPayload()).toEqual({
      keyId: 'rzp_test_123',
      otp: '123456',
    });

    nativeInvoke.mockResolvedValueOnce('{"otpResendResponse":true}');
    await expect(client.cards.otp.resend()).resolves.toEqual({
      success: true,
    });
    expect(nativeInvoke).toHaveBeenLastCalledWith(
      'cards.otp.resend.v1',
      '{"keyId":"rzp_test_123"}'
    );

    nativeInvoke.mockResolvedValueOnce('{"success":true}');
    await expect(client.cards.otp.redirect()).resolves.toEqual({
      success: true,
    });
    expect(nativeInvoke).toHaveBeenLastCalledWith(
      'cards.otp.redirect.v1',
      '{"keyId":"rzp_test_123"}'
    );

    nativeInvoke.mockResolvedValueOnce('{"success":true}');
    await expect(client.cards.otp.cancel()).resolves.toEqual({
      success: true,
    });
    expect(nativeInvoke).toHaveBeenLastCalledWith(
      'cards.otp.cancel.v1',
      '{"keyId":"rzp_test_123"}'
    );
  });

  test.each([{ currency: 'inr' }, { currency: 123 }, { recurring: 'true' }])(
    'rejects invalid payment method options before transport: %j',
    async (options) => {
      const client = createRazorpayCustomUI({ keyId: 'rzp_test_123' });

      await expect(
        client.paymentMethods.get(options as never)
      ).rejects.toMatchObject({ code: 'E_INVALID_ARGUMENT' });
      expect(nativeInvoke).not.toHaveBeenCalled();
    }
  );

  test('forwards only known payment method fields and native options', async () => {
    const client = createRazorpayCustomUI({ keyId: 'rzp_test_123' });
    nativeInvoke.mockResolvedValueOnce('{"card":true}');

    await client.paymentMethods.get({
      currency: 'INR',
      nativeOptions: {
        currency: 'USD',
        experimental_flag: true,
        recurring: false,
      },
      recurring: true,
      recurrng: false,
    } as never);

    expect(lastPayload()).toEqual({
      currency: 'INR',
      experimental_flag: true,
      keyId: 'rzp_test_123',
      recurring: true,
    });
  });

  test('validates non-interactive responses through the Android adapter', async () => {
    const client = createRazorpayCustomUI({ keyId: 'rzp_test_123' });
    nativeInvoke.mockResolvedValueOnce('{"data":[]}');

    await expect(client.upi.getApps()).rejects.toMatchObject({ code: 'E_SDK' });
  });

  test('maps payment submission and decodes its Android callback', async () => {
    nativeInvoke.mockResolvedValueOnce(paymentSuccessRedactedFixture);
    const client = createRazorpayCustomUI({ keyId: 'rzp_test_123' });

    await expect(
      client.payments.submit({
        amount: 12500,
        currency: 'INR',
        flow: 'collect',
        orderId: 'order_123',
        method: 'upi',
        vpa: 'customer@bank',
      })
    ).resolves.toMatchObject({
      data: {
        events: [
          { metadata: { status: 'verified' }, status: 'authorized' },
          [{ reason: 'declined' }],
        ],
        metadata: { status: 'authorized' },
        method: 'upi',
        status: 'captured',
      },
      razorpayOrderId: 'order_123',
      razorpayPaymentId: 'pay_123',
      razorpaySignature: 'signature_secret',
    });
    expect(nativeInvoke).toHaveBeenLastCalledWith(
      'payments.submit.v1',
      expect.any(String)
    );
    expect(lastPayload()).toEqual({
      keyId: 'rzp_test_123',
      options: {
        'amount': '12500',
        'currency': 'INR',
        '_[flow]': 'collect',
        'method': 'upi',
        'order_id': 'order_123',
        'vpa': 'customer@bank',
      },
    });
  });

  test('rejects blank OTP before transport', async () => {
    const client = createRazorpayCustomUI({ keyId: 'rzp_test_123' });

    await expect(client.cards.otp.submit({ otp: '  ' })).rejects.toMatchObject({
      code: 'E_INVALID_ARGUMENT',
    });
    expect(nativeInvoke).not.toHaveBeenCalled();
  });

  test('returns typed iOS OTP payment results through the public client', async () => {
    const client = createIOSRazorpayCustomUI({ keyId: 'rzp_test_123' });
    nativeInvoke.mockResolvedValueOnce(
      JSON.stringify({
        data: { status: 'authorized' },
        orderId: 'order_otp',
        paymentId: 'pay_otp',
        signature: 'signature_otp',
      })
    );

    await expect(client.cards.otp.submit({ otp: '123456' })).resolves.toEqual({
      payment: {
        data: { status: 'authorized' },
        razorpayOrderId: 'order_otp',
        razorpayPaymentId: 'pay_otp',
        razorpaySignature: 'signature_otp',
      },
      success: true,
    });
  });

  test('maps exact iOS OTP redirect and cancellation envelopes', async () => {
    const client = createIOSRazorpayCustomUI({ keyId: 'rzp_test_123' });
    nativeInvoke.mockResolvedValueOnce(cardOtpRedirectSuccessFixture);
    await expect(client.cards.otp.redirect()).resolves.toEqual({
      payment: {
        data: { method: 'card' },
        razorpayOrderId: 'order_redirect_fixture',
        razorpayPaymentId: 'pay_redirect_fixture',
        razorpaySignature: 'signature_redirect_fixture',
      },
      success: true,
    });

    nativeInvoke.mockResolvedValueOnce(cardOtpCancelFixture);
    await expect(client.cards.otp.cancel()).resolves.toEqual({ success: true });
  });

  test.each(['E_PAYMENT_FAILED', 'E_CANCELLED'])(
    'preserves iOS OTP redirect rejection %s',
    async (code) => {
      const client = createIOSRazorpayCustomUI({ keyId: 'rzp_test_123' });
      nativeInvoke.mockRejectedValueOnce({ code, message: 'Redirect failed.' });
      await expect(client.cards.otp.redirect()).rejects.toMatchObject({ code });
    }
  );

  test.each([
    [
      'E_INVALID_STATE',
      () =>
        createRazorpayCustomUI({
          keyId: 'rzp_test_123',
        }).upiTurbo.updateSession({ sessionToken: 'session_123' }),
    ],
    [
      'E_OTP_FAILED',
      () =>
        createRazorpayCustomUI({ keyId: 'rzp_test_123' }).cards.otp.submit({
          otp: '123456',
        }),
    ],
  ])('preserves native state error %s', async (code, invokeClient) => {
    nativeInvoke.mockRejectedValueOnce({ code, message: 'Native OTP error.' });
    await expect(invokeClient()).rejects.toMatchObject({ code });
  });

  test('uses platform-specific native error detail policies', async () => {
    const nativeError = {
      code: 'E_PAYMENT_FAILED',
      message: 'Payment failed.',
      userInfo: {
        sdkCode: 5,
        data: { events: [{ status: 'declined' }], reason: 'declined' },
      },
    };

    nativeInvoke.mockRejectedValueOnce(nativeError);
    await expect(
      createRazorpayCustomUI({ keyId: 'rzp_test_123' }).sdk.getVersions()
    ).rejects.toMatchObject({
      details: nativeError.userInfo,
    });

    nativeInvoke.mockRejectedValueOnce(nativeError);
    await expect(
      createIOSRazorpayCustomUI({ keyId: 'rzp_test_123' }).sdk.getVersions()
    ).rejects.toMatchObject({
      details: { sdkCode: 5 },
    });
  });

  test.each([
    { key_secret: 'server-only' },
    { keySecret: 'server-only' },
    { 'RAZORPAY-KEY SECRET': 'server-only' },
    { razorpay_secret_key: 'server-only' },
    { merchant_key_secret: 'server-only' },
    { 'api-secret-key': 'server-only' },
    { nested: { secret_key: 'server-only' } },
    { nested: [{ razorpay_key_secret: 'server-only' }] },
  ])(
    'rejects secret-shaped keys before every native invocation: %j',
    async (nativeOptions) => {
      const client = createRazorpayCustomUI({ keyId: 'rzp_test_123' });

      await expect(
        client.payments.submit({
          amount: 12500,
          currency: 'INR',
          orderId: 'order_123',
          nativeOptions: nativeOptions as never,
        })
      ).rejects.toMatchObject({
        code: 'E_INVALID_ARGUMENT',
        message: 'Request contains a server-only credential field.',
      });
      expect(nativeInvoke).not.toHaveBeenCalled();
    }
  );

  test('allows key IDs and unrelated secretary fields', async () => {
    nativeInvoke.mockResolvedValueOnce(
      '{"paymentId":"pay_123","data":{"status":"authorized"}}'
    );
    const client = createRazorpayCustomUI({ keyId: 'rzp_test_123' });

    await expect(
      client.payments.submit({
        amount: 12500,
        currency: 'INR',
        orderId: 'order_123',
        nativeOptions: { secretary: 'allowed' },
      })
    ).resolves.toMatchObject({ razorpayPaymentId: 'pay_123' });
    expect(lastPayload()).toMatchObject({
      keyId: 'rzp_test_123',
      options: { secretary: 'allowed' },
    });
  });

  test('applies secret-key rejection to non-payment option payloads', async () => {
    const client = createRazorpayCustomUI({ keyId: 'rzp_test_123' });
    await expect(
      client.paymentMethods.get({
        nativeOptions: {
          experiments: [{ key_secret: 'server-only' }],
        },
      })
    ).rejects.toMatchObject({ code: 'E_INVALID_ARGUMENT' });
    expect(nativeInvoke).not.toHaveBeenCalled();
  });

  test('rejects non-JSON objects and cycles before they can alter serialization', async () => {
    const client = createRazorpayCustomUI({ keyId: 'rzp_test_123' });
    const disguised = Object.create({
      toJSON: () => ({ key_secret: 'server-only' }),
    });
    await expect(
      client.payments.submit({
        amount: 12500,
        currency: 'INR',
        orderId: 'order_123',
        nativeOptions: { disguised } as never,
      })
    ).rejects.toMatchObject({ code: 'E_INVALID_ARGUMENT' });

    const circular: Record<string, unknown> = {};
    circular.self = circular;
    await expect(
      client.paymentMethods.get({ nativeOptions: circular as never })
    ).rejects.toMatchObject({ code: 'E_INVALID_ARGUMENT' });
    expect(nativeInvoke).not.toHaveBeenCalled();
  });

  test('rejects invalid extended inputs before transport', async () => {
    const client = createRazorpayCustomUI({ keyId: 'rzp_test_123' });

    await expect(
      client.paymentMethods.get(null as never)
    ).rejects.toMatchObject({ code: 'E_INVALID_ARGUMENT' });
    await expect(client.upi.getApps(null as never)).rejects.toMatchObject({
      code: 'E_INVALID_ARGUMENT',
    });
    await expect(
      client.assets.getBankLogo(null as never)
    ).rejects.toMatchObject({ code: 'E_INVALID_ARGUMENT' });
    await expect(
      client.subscriptions.getAmount(null as never)
    ).rejects.toMatchObject({ code: 'E_INVALID_ARGUMENT' });
    await expect(
      client.externalPayments.submit(null as never)
    ).rejects.toMatchObject({ code: 'E_INVALID_ARGUMENT' });

    await expect(client.upi.validateVpa('  ')).rejects.toMatchObject({
      code: 'E_INVALID_ARGUMENT',
    });
    await expect(client.upi.isUserRegisteredOnGPay('  ')).rejects.toMatchObject(
      { code: 'E_INVALID_ARGUMENT' }
    );
    await expect(
      client.subscriptions.getAmount({ subscriptionId: '  ' })
    ).rejects.toMatchObject({ code: 'E_INVALID_ARGUMENT' });
    await expect(client.assets.getBankLogo('  ')).rejects.toMatchObject({
      code: 'E_INVALID_ARGUMENT',
    });
    await expect(
      client.recommendations.get({ amount: undefined } as never)
    ).rejects.toMatchObject({ code: 'E_INVALID_ARGUMENT' });
    expect(nativeInvoke).not.toHaveBeenCalled();
  });

  test('keeps Android subscription options unavailable before transport', async () => {
    const client = createRazorpayCustomUI({ keyId: 'rzp_test_123' });

    await expect(
      client.subscriptions.getAmount({
        options: { subscription_id: 'sub_123' },
      })
    ).rejects.toMatchObject({ code: 'E_UNAVAILABLE' });
    expect(nativeInvoke).not.toHaveBeenCalled();
  });

  test('maps iOS subscription options through the wrapped options payload', async () => {
    const client = createIOSRazorpayCustomUI({ keyId: 'rzp_test_123' });
    nativeInvoke.mockResolvedValueOnce('{"amount":"12500"}');

    await expect(
      client.subscriptions.getAmount({
        options: { subscription_id: 'sub_123' },
      })
    ).resolves.toEqual({ amount: '12500' });
    expect(nativeInvoke).toHaveBeenLastCalledWith(
      'subscriptions.getAmount.v1',
      expect.any(String)
    );
    expect(lastPayload()).toEqual({
      keyId: 'rzp_test_123',
      options: { subscription_id: 'sub_123' },
    });
  });

  test('keeps platform-only wallet capabilities unavailable before transport', async () => {
    const android = createRazorpayCustomUI({ keyId: 'rzp_test_123' });
    const ios = createIOSRazorpayCustomUI({ keyId: 'rzp_test_123' });

    await expect(
      android.wallets.payWithCred({ amount: '12500' })
    ).rejects.toMatchObject({
      code: 'E_UNAVAILABLE',
    });
    await expect(
      ios.upi.isUserRegisteredOnGPay('9000000000')
    ).rejects.toMatchObject({
      code: 'E_UNAVAILABLE',
    });
    await expect(ios.wallets.isCredInstalled()).rejects.toMatchObject({
      code: 'E_UNAVAILABLE',
    });
    expect(nativeInvoke).not.toHaveBeenCalled();
  });

  test('maps iOS CRED payment through the existing payment success contract', async () => {
    const client = createIOSRazorpayCustomUI({ keyId: 'rzp_test_123' });
    nativeInvoke.mockResolvedValueOnce(
      JSON.stringify({
        data: { method: 'cred', razorpay_order_id: 'order_123' },
        orderId: 'order_123',
        paymentId: 'pay_cred',
      })
    );

    await expect(
      client.wallets.payWithCred({ amount: '12500', order_id: 'order_123' })
    ).resolves.toEqual({
      data: { method: 'cred', razorpay_order_id: 'order_123' },
      razorpayOrderId: 'order_123',
      razorpayPaymentId: 'pay_cred',
    });
    expect(nativeInvoke).toHaveBeenLastCalledWith(
      'wallets.payWithCred.v1',
      expect.any(String)
    );
    expect(lastPayload()).toEqual({
      keyId: 'rzp_test_123',
      options: { amount: '12500', order_id: 'order_123' },
    });
  });

  test('maps plugin-backed payment operations with platform availability', async () => {
    const android = createRazorpayCustomUI({ keyId: 'rzp_test_123' });
    const ios = createIOSRazorpayCustomUI({ keyId: 'rzp_test_123' });

    await expect(
      android.externalPayments.submit({ entityIds: ['entity_1'], options: {} })
    ).rejects.toMatchObject({ code: 'E_UNAVAILABLE' });
    expect(nativeInvoke).not.toHaveBeenCalled();

    nativeInvoke.mockResolvedValueOnce(
      JSON.stringify({ data: { method: 'external' }, paymentId: 'pay_ext' })
    );
    await expect(
      ios.externalPayments.submit({
        entityIds: ['entity_1'],
        options: { amount: '12500' },
      })
    ).resolves.toEqual({
      data: { method: 'external' },
      razorpayPaymentId: 'pay_ext',
    });
    expect(nativeInvoke).toHaveBeenLastCalledWith(
      'externalPayments.submit.v1',
      expect.any(String)
    );
    expect(lastPayload()).toEqual({
      entityIds: ['entity_1'],
      keyId: 'rzp_test_123',
      options: { amount: '12500' },
    });

    nativeInvoke.mockResolvedValueOnce(
      JSON.stringify({ data: { method: 'amazonpay' }, paymentId: 'pay_amz' })
    );
    await expect(
      android.wallets.payWithAmazonPay({ amount: '12500' })
    ).resolves.toEqual({
      data: { method: 'amazonpay' },
      razorpayPaymentId: 'pay_amz',
    });
    expect(nativeInvoke).toHaveBeenLastCalledWith(
      'wallets.payWithAmazonPay.v1',
      expect.any(String)
    );
    expect(lastPayload()).toEqual({
      keyId: 'rzp_test_123',
      options: { amount: '12500' },
    });
  });

  test('maps UPI Turbo operations through versioned transport envelopes', async () => {
    const client = createRazorpayCustomUI({ keyId: 'rzp_test_123' });

    nativeInvoke.mockResolvedValueOnce('{"success":true}');
    await expect(
      client.upiTurbo.initialize({
        customerMobile: '9000000000',
        sessionToken: 'session_123',
      })
    ).resolves.toEqual({ success: true });
    expect(nativeInvoke).toHaveBeenLastCalledWith(
      'upiTurbo.initialize.v1',
      expect.any(String)
    );
    expect(lastPayload()).toEqual({
      customerMobile: '9000000000',
      keyId: 'rzp_test_123',
      sessionToken: 'session_123',
    });

    nativeInvoke.mockResolvedValueOnce('{"success":true}');
    await expect(
      client.upiTurbo.updateSession({ sessionToken: 'session_456' })
    ).resolves.toEqual({ success: true });
    expect(nativeInvoke).toHaveBeenLastCalledWith(
      'upiTurbo.updateSession.v1',
      expect.any(String)
    );
    expect(lastPayload()).toEqual({
      keyId: 'rzp_test_123',
      sessionToken: 'session_456',
    });

    nativeInvoke.mockResolvedValueOnce('{"data":{"linked":true}}');
    await expect(
      client.upiTurbo.accounts.perform({
        action: 'link',
        account: { id: 'acc_123' },
      })
    ).resolves.toEqual({ data: { linked: true } });
    expect(nativeInvoke).toHaveBeenLastCalledWith(
      'upiTurbo.accounts.v1',
      expect.any(String)
    );
    expect(lastPayload()).toEqual({
      account: { id: 'acc_123' },
      action: 'link',
      keyId: 'rzp_test_123',
    });

    nativeInvoke.mockResolvedValueOnce('{"data":{"balance":"1000"}}');
    await expect(
      client.upiTurbo.balance.get({ account: { id: 'acc_123' } })
    ).resolves.toEqual({ data: { balance: '1000' } });
    expect(nativeInvoke).toHaveBeenLastCalledWith(
      'upiTurbo.balance.v1',
      expect.any(String)
    );
    expect(lastPayload()).toEqual({
      account: { id: 'acc_123' },
      keyId: 'rzp_test_123',
    });

    nativeInvoke.mockResolvedValueOnce('{"data":{"pin":"set"}}');
    await expect(
      client.upiTurbo.pin.perform({
        action: 'setWithUi',
        account: { id: 'acc_123' },
        card: { last4: '1111' },
      })
    ).resolves.toEqual({ data: { pin: 'set' } });
    expect(nativeInvoke).toHaveBeenLastCalledWith(
      'upiTurbo.pin.v1',
      expect.any(String)
    );
    expect(lastPayload()).toEqual({
      account: { id: 'acc_123' },
      action: 'setWithUi',
      card: { last4: '1111' },
      keyId: 'rzp_test_123',
    });

    nativeInvoke.mockResolvedValueOnce('{"data":{"configured":true}}');
    await expect(
      client.upiTurbo.tpv.perform({
        action: 'configure',
        bankAccount: { ifsc: 'HDFC0001' },
        customerId: 'cust_123',
        orderId: 'order_123',
      })
    ).resolves.toEqual({ data: { configured: true } });
    expect(nativeInvoke).toHaveBeenLastCalledWith(
      'upiTurbo.tpv.v1',
      expect.any(String)
    );
    expect(lastPayload()).toEqual({
      action: 'configure',
      bankAccount: { ifsc: 'HDFC0001' },
      customerId: 'cust_123',
      keyId: 'rzp_test_123',
      orderId: 'order_123',
    });

    nativeInvoke.mockResolvedValueOnce('{"data":{"mandate":"created"}}');
    await expect(
      client.upiTurbo.mandates.perform({
        action: 'create',
        requestBody: { amount: '12500' },
      })
    ).resolves.toEqual({ data: { mandate: 'created' } });
    expect(nativeInvoke).toHaveBeenLastCalledWith(
      'upiTurbo.mandates.v1',
      expect.any(String)
    );
    expect(lastPayload()).toEqual({
      action: 'create',
      keyId: 'rzp_test_123',
      requestBody: { amount: '12500' },
    });

    nativeInvoke.mockResolvedValueOnce(
      JSON.stringify({ data: { method: 'upiTurbo' }, paymentId: 'pay_turbo' })
    );
    await expect(
      client.upiTurbo.payments.submit({ amount: '12500' })
    ).resolves.toEqual({
      data: { method: 'upiTurbo' },
      razorpayPaymentId: 'pay_turbo',
    });
    expect(nativeInvoke).toHaveBeenLastCalledWith(
      'upiTurbo.payments.submit.v1',
      expect.any(String)
    );
    expect(lastPayload()).toEqual({
      keyId: 'rzp_test_123',
      options: { amount: '12500' },
    });

    nativeInvoke.mockResolvedValueOnce('{"success":true}');
    await expect(client.upiTurbo.clear()).resolves.toEqual({ success: true });
    expect(nativeInvoke).toHaveBeenLastCalledWith(
      'upiTurbo.clear.v1',
      '{"keyId":"rzp_test_123"}'
    );

    nativeInvoke.mockResolvedValueOnce('{"success":true}');
    await expect(client.upiTurbo.destroy()).resolves.toEqual({ success: true });
    expect(nativeInvoke).toHaveBeenLastCalledWith(
      'upiTurbo.destroy.v1',
      '{"keyId":"rzp_test_123"}'
    );
  });

  test('rejects invalid plugin-backed inputs before transport', async () => {
    const client = createRazorpayCustomUI({ keyId: 'rzp_test_123' });

    await expect(
      client.externalPayments.submit({ entityIds: [], options: {} })
    ).rejects.toMatchObject({ code: 'E_INVALID_ARGUMENT' });
    await expect(
      client.wallets.payWithAmazonPay({ amount: undefined } as never)
    ).rejects.toMatchObject({ code: 'E_INVALID_ARGUMENT' });
    await expect(
      client.upiTurbo.initialize({ sessionToken: '  ' })
    ).rejects.toMatchObject({ code: 'E_INVALID_ARGUMENT' });
    await expect(
      client.upiTurbo.initialize({
        color: '  ',
        sessionToken: 'session_123',
      })
    ).rejects.toMatchObject({ code: 'E_INVALID_ARGUMENT' });
    await expect(
      client.upiTurbo.initialize({
        feeBearer: 'merchant' as never,
        sessionToken: 'session_123',
      })
    ).rejects.toMatchObject({ code: 'E_INVALID_ARGUMENT' });
    await expect(
      client.upiTurbo.accounts.perform({ action: 'bad' } as never)
    ).rejects.toMatchObject({ code: 'E_INVALID_ARGUMENT' });
    await expect(
      client.upiTurbo.accounts.perform({ action: 'link' } as never)
    ).rejects.toMatchObject({ code: 'E_INVALID_ARGUMENT' });
    await expect(
      client.upiTurbo.accounts.perform({ action: 'delink' } as never)
    ).rejects.toMatchObject({ code: 'E_INVALID_ARGUMENT' });
    await expect(
      client.upiTurbo.balance.get({ account: [] as never })
    ).rejects.toMatchObject({ code: 'E_INVALID_ARGUMENT' });
    await expect(
      client.upiTurbo.pin.perform({ action: 'change' } as never)
    ).rejects.toMatchObject({ code: 'E_INVALID_ARGUMENT' });
    await expect(
      client.upiTurbo.tpv.perform({ action: 'configure' } as never)
    ).rejects.toMatchObject({ code: 'E_INVALID_ARGUMENT' });
    await expect(
      client.upiTurbo.mandates.perform({ action: 'create' } as never)
    ).rejects.toMatchObject({ code: 'E_INVALID_ARGUMENT' });
    expect(nativeInvoke).not.toHaveBeenCalled();
  });
});
