import { describe, expect, test } from 'vitest';

import {
  operations,
  decodeJson,
  serializeExternalPaymentRequest,
  serializeJsonOptionsRequest,
  serializeAssetLogoRequest,
  serializeCardOtpSubmitRequest,
  serializePaymentRequest,
  serializeRecommendationsRequest,
  serializeSubscriptionAmountRequest,
  serializeUpiTurboAccountsRequest,
  serializeUpiTurboInitializeRequest,
  serializeUpiTurboMandatesRequest,
  serializeUpiTurboPinRequest,
  serializeUpiTurboSuccessRequest,
  serializeUpiTurboTpvRequest,
  toRazorpayCustomUIError,
} from '../contract/index';
import { RazorpayCustomUIError } from '../types';
import {
  RAZORPAY_CUSTOM_UI_ERROR_CODES,
  type RazorpayCustomUIErrorCode,
} from '../types/errors';

describe('public/native contract', () => {
  test('does not echo malformed native JSON in public errors', () => {
    const secret = '4111111111111111';
    try {
      decodeJson(
        `{"card":"${secret}"`,
        operations.paymentsSubmit,
        (value) => value
      );
      throw new Error('Expected malformed JSON to fail.');
    } catch (error) {
      expect(error).toBeInstanceOf(RazorpayCustomUIError);
      expect(JSON.stringify(error)).not.toContain(secret);
      expect((error as RazorpayCustomUIError).details).toBeUndefined();
    }
  });

  test('uses versioned operation names', () => {
    expect(operations).toEqual({
      cardsOtpCancel: 'cards.otp.cancel.v1',
      cardsOtpData: 'cards.otp.getData.v1',
      cardsOtpEligibility: 'cards.otp.checkEligibility.v1',
      cardsOtpRedirect: 'cards.otp.redirect.v1',
      cardsOtpResend: 'cards.otp.resend.v1',
      cardsOtpSubmit: 'cards.otp.submit.v1',
      cardsValidate: 'cards.validate.v1',
      assetsBankLogo: 'assets.getBankLogo.v1',
      assetsWalletLogo: 'assets.getWalletLogo.v1',
      assetsWalletSquareLogo: 'assets.getWalletSquareLogo.v1',
      paymentMethodsGet: 'paymentMethods.get.v1',
      paymentsSubmit: 'payments.submit.v1',
      recommendationsGet: 'recommendations.get.v1',
      sdkVersions: 'sdk.getVersions.v1',
      subscriptionsAmount: 'subscriptions.getAmount.v1',
      upiAppsGet: 'upi.getApps.v1',
      upiGPayRegistered: 'upi.isUserRegisteredOnGPay.v1',
      upiValidateVpa: 'upi.validateVpa.v1',
      walletsCredInstalled: 'wallets.isCredInstalled.v1',
      walletsPayWithCred: 'wallets.payWithCred.v1',
      walletsPayWithAmazonPay: 'wallets.payWithAmazonPay.v1',
      externalPaymentsSubmit: 'externalPayments.submit.v1',
      upiTurboInitialize: 'upiTurbo.initialize.v1',
      upiTurboUpdateSession: 'upiTurbo.updateSession.v1',
      upiTurboAccounts: 'upiTurbo.accounts.v1',
      upiTurboBalance: 'upiTurbo.balance.v1',
      upiTurboPin: 'upiTurbo.pin.v1',
      upiTurboTpv: 'upiTurbo.tpv.v1',
      upiTurboMandates: 'upiTurbo.mandates.v1',
      upiTurboPaymentsSubmit: 'upiTurbo.payments.submit.v1',
      upiTurboClear: 'upiTurbo.clear.v1',
      upiTurboDestroy: 'upiTurbo.destroy.v1',
    });
  });

  test('maps typed payment fields and preserves forward-compatible options', () => {
    expect(
      serializePaymentRequest({
        amount: 12500,
        currency: 'INR',
        flow: 'collect',
        orderId: 'order_123',
        method: 'upi',
        nativeOptions: { experimental_flag: true, currency: 'USD' },
        vpa: 'customer@bank',
      })
    ).toEqual({
      'amount': '12500',
      'currency': 'INR',
      'experimental_flag': true,
      '_[flow]': 'collect',
      'method': 'upi',
      'order_id': 'order_123',
      'vpa': 'customer@bank',
    });
  });

  test('serializes direct Custom UI payment instruments without hosted fields', () => {
    expect([
      serializePaymentRequest({
        amount: 12500,
        card: {
          cvv: '123',
          expiryMonth: '12',
          expiryYear: '30',
          name: 'Test Customer',
          number: '4111111111111111',
        },
        currency: 'INR',
        method: 'card',
        orderId: 'order_card',
      }),
      serializePaymentRequest({
        amount: 12500,
        bank: 'HDFC',
        currency: 'INR',
        method: 'netbanking',
        orderId: 'order_bank',
      }),
      serializePaymentRequest({
        amount: 12500,
        currency: 'INR',
        method: 'wallet',
        orderId: 'order_wallet',
        wallet: 'payzapp',
      }),
      serializePaymentRequest({
        amount: 12500,
        currency: 'INR',
        customerId: 'cust_123',
        flow: 'intent',
        method: 'upi',
        orderId: 'order_upi',
        recurring: true,
        upiAppPackageName: 'com.phonepe.app',
      }),
    ]).toEqual([
      {
        'amount': '12500',
        'card[cvv]': '123',
        'card[expiry_month]': '12',
        'card[expiry_year]': '30',
        'card[name]': 'Test Customer',
        'card[number]': '4111111111111111',
        'currency': 'INR',
        'method': 'card',
        'order_id': 'order_card',
      },
      {
        amount: '12500',
        bank: 'HDFC',
        currency: 'INR',
        method: 'netbanking',
        order_id: 'order_bank',
      },
      {
        amount: '12500',
        currency: 'INR',
        method: 'wallet',
        order_id: 'order_wallet',
        wallet: 'payzapp',
      },
      {
        '_[flow]': 'intent',
        'amount': '12500',
        'currency': 'INR',
        'customer_id': 'cust_123',
        'method': 'upi',
        'order_id': 'order_upi',
        'recurring': true,
        'upi_app_package_name': 'com.phonepe.app',
      },
    ]);
  });

  test('rejects an incomplete payment request before native code', () => {
    expect(() =>
      serializePaymentRequest({ amount: 1, currency: '', orderId: 'order_123' })
    ).toThrow(RazorpayCustomUIError);
  });

  test.each([
    [{ amount: 0, currency: 'INR', orderId: 'order_123' }, 'amount'],
    [{ amount: -1, currency: 'INR', orderId: 'order_123' }, 'amount'],
    [{ amount: 1.5, currency: 'INR', orderId: 'order_123' }, 'amount'],
    [{ amount: Number.NaN, currency: 'INR', orderId: 'order_123' }, 'amount'],
    [{ amount: '1.5', currency: 'INR', orderId: 'order_123' }, 'amount'],
    [
      { amount: '9'.repeat(400), currency: 'INR', orderId: 'order_123' },
      'amount',
    ],
    [{ amount: 1, currency: 'inr', orderId: 'order_123' }, 'currency'],
    [{ amount: 1, currency: 'INR', orderId: 42 }, 'orderId'],
    [null, 'request'],
  ])('rejects invalid runtime payment input %j', (request, _field) => {
    expect(() => serializePaymentRequest(request as never)).toThrowError(
      expect.objectContaining({ code: 'E_INVALID_ARGUMENT' })
    );
  });

  test.each([
    [{ method: 'card' }, 'card'],
    [{ method: 'card', card: { number: '4111111111111111' } }, 'card'],
    [{ method: 'netbanking' }, 'bank'],
    [{ method: 'wallet' }, 'wallet'],
    [{ method: 'upi', flow: 'collect' }, 'vpa'],
    [{ method: 'upi', flow: 'intent' }, 'upiAppPackageName'],
    [{ method: 'wallet', wallet: 'payzapp', bank: 'HDFC' }, 'bank'],
    [{ method: [] }, 'method'],
  ])(
    'rejects incomplete or incompatible method fields %j',
    (fields, _field) => {
      expect(() =>
        serializePaymentRequest({
          amount: 12500,
          currency: 'INR',
          orderId: 'order_123',
          ...fields,
        } as never)
      ).toThrowError(expect.objectContaining({ code: 'E_INVALID_ARGUMENT' }));
    }
  );

  test('serializes OTP submission without retaining extra payment fields', () => {
    expect(serializeCardOtpSubmitRequest({ otp: '123456' })).toEqual({
      otp: '123456',
    });
  });

  test('rejects a blank OTP before native code', () => {
    expect(() => serializeCardOtpSubmitRequest({ otp: '  ' })).toThrow(
      RazorpayCustomUIError
    );
    expect(() => serializeCardOtpSubmitRequest(null as never)).toThrow(
      RazorpayCustomUIError
    );
    expect(() =>
      serializeCardOtpSubmitRequest({ otp: 123456 } as never)
    ).toThrow(RazorpayCustomUIError);
  });

  test('serializes subscription amount requests explicitly', () => {
    expect(
      serializeSubscriptionAmountRequest({ subscriptionId: 'sub_123' })
    ).toEqual({ subscriptionId: 'sub_123' });
    expect(
      serializeSubscriptionAmountRequest({
        options: { subscription_id: 'sub_123' },
      })
    ).toEqual({ options: { subscription_id: 'sub_123' } });
  });

  test('wraps recommendation options and rejects non-JSON values', () => {
    expect(serializeRecommendationsRequest()).toEqual({ options: {} });
    expect(serializeRecommendationsRequest({ amount: '12500' })).toEqual({
      options: { amount: '12500' },
    });
    expect(() => serializeRecommendationsRequest([] as never)).toThrow(
      RazorpayCustomUIError
    );
    expect(() =>
      serializeRecommendationsRequest({ amount: undefined } as never)
    ).toThrow(RazorpayCustomUIError);
  });

  test('validates subscription and logo inputs before native code', () => {
    expect(() =>
      serializeSubscriptionAmountRequest({ subscriptionId: '  ' })
    ).toThrow(RazorpayCustomUIError);
    expect(() => serializeAssetLogoRequest('  ', 'bankCode')).toThrow(
      RazorpayCustomUIError
    );
    expect(serializeAssetLogoRequest('HDFC', 'bankCode')).toEqual({
      bankCode: 'HDFC',
    });
    expect(serializeAssetLogoRequest('payzapp', 'walletName')).toEqual({
      walletName: 'payzapp',
    });
  });

  test('serializes external payment and JSON option requests', () => {
    expect(
      serializeExternalPaymentRequest({
        entityIds: ['entity_1', 'entity_2'],
        options: { amount: '12500' },
      })
    ).toEqual({
      entityIds: ['entity_1', 'entity_2'],
      options: { amount: '12500' },
    });
    expect(serializeJsonOptionsRequest({ amount: '12500' })).toEqual({
      options: { amount: '12500' },
    });
    expect(() =>
      serializeExternalPaymentRequest({ entityIds: [], options: {} })
    ).toThrow(RazorpayCustomUIError);
    expect(() => serializeJsonOptionsRequest([] as never)).toThrow(
      RazorpayCustomUIError
    );
    expect(() =>
      serializeJsonOptionsRequest({ amount: Number.POSITIVE_INFINITY })
    ).toThrow(RazorpayCustomUIError);
  });

  test('serializes and validates UPI Turbo requests', () => {
    expect(
      serializeUpiTurboInitializeRequest({
        color: '#0f62fe',
        customerId: 'cust_123',
        customerMobile: '9000000000',
        feeBearer: true,
        sessionToken: 'session_123',
      })
    ).toEqual({
      color: '#0f62fe',
      customerId: 'cust_123',
      customerMobile: '9000000000',
      feeBearer: true,
      sessionToken: 'session_123',
    });
    expect(
      serializeUpiTurboSuccessRequest({ sessionToken: 'session_123' })
    ).toEqual({ sessionToken: 'session_123' });
    expect(
      serializeUpiTurboAccountsRequest({
        action: 'link',
        account: { id: 'acc_123' },
      })
    ).toEqual({ action: 'link', account: { id: 'acc_123' } });
    expect(() =>
      serializeUpiTurboInitializeRequest({ sessionToken: '  ' })
    ).toThrow(RazorpayCustomUIError);
    expect(() =>
      serializeUpiTurboInitializeRequest({
        color: '  ',
        sessionToken: 'session_123',
      })
    ).toThrow(RazorpayCustomUIError);
    expect(() =>
      serializeUpiTurboInitializeRequest({
        feeBearer: 'merchant' as never,
        sessionToken: 'session_123',
      })
    ).toThrow(RazorpayCustomUIError);
    expect(() =>
      serializeUpiTurboAccountsRequest({ action: 'bad' } as never)
    ).toThrow(RazorpayCustomUIError);
    expect(() =>
      serializeUpiTurboAccountsRequest({
        action: 'link',
        account: { id: undefined },
      } as never)
    ).toThrow(RazorpayCustomUIError);
    expect(() =>
      serializeUpiTurboAccountsRequest({ action: 'delink' })
    ).toThrow(RazorpayCustomUIError);
    expect(() => serializeUpiTurboPinRequest({ action: 'reset' })).toThrow(
      RazorpayCustomUIError
    );
    expect(() => serializeUpiTurboTpvRequest({ action: 'link' })).toThrow(
      RazorpayCustomUIError
    );
    expect(() =>
      serializeUpiTurboMandatesRequest({ action: 'create' })
    ).toThrow(RazorpayCustomUIError);
    expect(() =>
      serializeUpiTurboAccountsRequest({
        action: 'linkWithUi',
        bankAccount: [],
      } as never)
    ).toThrow(RazorpayCustomUIError);
    expect(() =>
      serializeUpiTurboPinRequest({
        action: 'reset',
        account: {},
        card: true,
      } as never)
    ).toThrow(RazorpayCustomUIError);
    expect(() =>
      serializeUpiTurboMandatesRequest({
        action: 'manage',
        mandate: null,
      } as never)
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

  test('filters native error details with the callback allowlist', () => {
    expect(
      toRazorpayCustomUIError({
        code: 'E_OTP_FAILED',
        message: 'OTP submission failed.',
        userInfo: {
          reason: 'incorrect',
          sdk_code: 400,
          customer_contact: '9000000000',
          nested: { status: 'failed', token: 'private' },
        },
      })
    ).toMatchObject({
      code: 'E_OTP_FAILED',
      details: { reason: 'incorrect', sdk_code: 400 },
    });
  });

  test('preserves every declared public native error code', () => {
    const expected = [
      'E_BUSY',
      'E_CANCELLED',
      'E_INVALID_ARGUMENT',
      'E_INVALID_STATE',
      'E_NOT_IMPLEMENTED',
      'E_OTP_FAILED',
      'E_PAYMENT_FAILED',
      'E_SDK',
      'E_UNAVAILABLE',
    ] as const satisfies readonly RazorpayCustomUIErrorCode[];

    expect([...RAZORPAY_CUSTOM_UI_ERROR_CODES]).toEqual(expected);
    for (const code of expected) {
      expect(
        toRazorpayCustomUIError({ code, message: 'native error' })
      ).toMatchObject({ code });
    }
    expect(toRazorpayCustomUIError({ code: 'E_UNKNOWN' })).toMatchObject({
      code: 'E_SDK',
    });
  });
});
