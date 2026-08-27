import { describe, expect, test } from 'vitest';

import {
  decodeCardOtpCancel,
  decodeCardOtpData,
  decodeCardOtpEligibility,
  decodeCardOtpRedirect,
  decodeCardOtpResend,
  decodeCardOtpSubmit,
  decodeCardValidation,
  decodeCredInstalled,
  decodeLogoUrl,
  decodePaymentMethods,
  decodePaymentSuccess,
  decodeRecommendations,
  decodeSdkVersions,
  decodeSubscriptionAmount,
  decodeUpiTurboData,
  decodeUpiTurboSuccess,
  decodeUpiApps,
  decodeUpiGPayRegistration,
  decodeUpiVpaValidation,
} from '../contract/android';
import { toAndroidRazorpayCustomUIError } from '../contract';
import { RazorpayCustomUIError } from '../types';
import { readAndroidFixture } from './nativeFixtures';

const paymentSuccessRedactedFixture = readAndroidFixture(
  'payment-success-redacted'
);

describe('Android discovery and validation contract', () => {
  test('decodes the pinned ApplicationDetails fields into stable UPI apps', () => {
    expect(
      decodeUpiApps(
        JSON.stringify([
          {
            appLogo: 'https://cdn.example/phonepe.png',
            appName: 'PhonePe',
            iconBase64: 'AAAA',
            packageName: 'com.phonepe.app',
          },
        ])
      )
    ).toEqual([
      {
        iconBase64: 'AAAA',
        iconUrl: 'https://cdn.example/phonepe.png',
        name: 'PhonePe',
        packageName: 'com.phonepe.app',
        raw: {
          appLogo: 'https://cdn.example/phonepe.png',
          appName: 'PhonePe',
          iconBase64: 'AAAA',
          packageName: 'com.phonepe.app',
        },
      },
    ]);
  });

  test('retains unknown payment-method fields only in raw', () => {
    const raw = {
      card: true,
      netbanking: { YESB: 'Yes Bank' },
      netbanking_2_0: { HDFC: { bank_name: 'HDFC Bank' } },
      upi: true,
      wallet: { mobikwik: true },
    };

    expect(decodePaymentMethods(JSON.stringify(raw))).toEqual({
      card: true,
      netbanking: { YESB: 'Yes Bank' },
      raw,
      upi: true,
      wallet: { mobikwik: true },
    });
  });

  test('decodes card network and expected length when the SDK supplies them', () => {
    expect(
      decodeCardValidation(
        JSON.stringify({
          expectedLength: 16,
          isValid: true,
          network: 'visa',
        })
      )
    ).toEqual({ expectedLength: 16, isValid: true, network: 'visa' });
  });

  test('decodes Android extended native capability envelopes', () => {
    expect(decodeSdkVersions('{"android":"3.10.15","ios":null}')).toEqual({
      android: '3.10.15',
      ios: null,
    });
    expect(
      decodeUpiVpaValidation('{"isValid":true,"data":{"success":true}}')
    ).toEqual({
      data: { success: true },
      isValid: true,
    });
    expect(decodeUpiGPayRegistration('{"isRegistered":false}')).toEqual({
      isRegistered: false,
    });
    expect(decodeRecommendations('{"data":{"instrument":"upi"}}')).toEqual({
      data: { instrument: 'upi' },
    });
    expect(decodeSubscriptionAmount('{"amount":"12500"}')).toEqual({
      amount: '12500',
    });
    expect(decodeLogoUrl('{"url":"https://cdn.example/logo.png"}')).toEqual({
      url: 'https://cdn.example/logo.png',
    });
    expect(decodeLogoUrl('{"url":null}')).toEqual({ url: null });
    expect(decodeCredInstalled('{"isInstalled":true}')).toEqual({
      isInstalled: true,
    });
  });

  test('rejects malformed Android extended native envelopes', () => {
    for (const envelope of [
      '[]',
      '{}',
      '{"android":null,"ios":null}',
      '{"android":"","ios":null}',
      '{"android":3.10,"ios":null}',
      '{"android":"3.10.15","ios":"2.2.1"}',
    ]) {
      expect(() => decodeSdkVersions(envelope)).toThrow(RazorpayCustomUIError);
    }
    expect(() => decodeUpiVpaValidation('{"isValid":true}')).toThrow(
      RazorpayCustomUIError
    );
    expect(() =>
      decodeUpiVpaValidation(
        '{"isValid":true,"data":{"success":true,"vpa":"customer@upi"}}'
      )
    ).toThrow(RazorpayCustomUIError);
    expect(() =>
      decodeUpiVpaValidation('{"isValid":true,"data":{"success":false}}')
    ).toThrow(RazorpayCustomUIError);
    expect(() => decodeUpiGPayRegistration('{"isRegistered":"yes"}')).toThrow(
      RazorpayCustomUIError
    );
    expect(() => decodeRecommendations('{"data":[]}')).toThrow(
      RazorpayCustomUIError
    );
    expect(() => decodeSubscriptionAmount('{"amount":12500}')).toThrow(
      RazorpayCustomUIError
    );
    expect(() => decodeLogoUrl('{"url":""}')).toThrow(RazorpayCustomUIError);
    expect(() => decodeCredInstalled('{"isInstalled":"true"}')).toThrow(
      RazorpayCustomUIError
    );
  });

  test('decodes shared Android UPI Turbo semantic envelopes', () => {
    expect(decodeUpiTurboSuccess('{"success":true}')).toEqual({
      success: true,
    });
    expect(decodeUpiTurboData('{"data":{"status":"linked"}}')).toEqual({
      data: { status: 'linked' },
    });
  });

  test('rejects malformed Android UPI Turbo semantic envelopes', () => {
    expect(() => decodeUpiTurboSuccess('{"success":false}')).toThrow(
      RazorpayCustomUIError
    );
    expect(() => decodeUpiTurboData('{"data":[]}')).toThrow(
      RazorpayCustomUIError
    );
  });

  test('decodes Android CardsFlowCallback envelopes into stable OTP results', () => {
    expect(decodeCardOtpEligibility('{"isNativeOtpEnabled":true}')).toEqual({
      isEligible: true,
    });
    expect(decodeCardOtpData('{"otpGenerateResponse":true}')).toEqual({
      success: true,
    });
    expect(decodeCardOtpResend('{"otpResendResponse":true}')).toEqual({
      success: true,
    });
    expect(decodeCardOtpSubmit('{"onOtpSubmitError":false}')).toEqual({
      success: true,
    });
    expect(decodeCardOtpSubmit('{"onOtpSubmitError":true}')).toEqual({
      success: false,
    });
    expect(decodeCardOtpRedirect('{"success":true}')).toEqual({
      success: true,
    });
    expect(decodeCardOtpCancel('{"success":true}')).toEqual({
      success: true,
    });
  });

  test('rejects malformed Android OTP envelopes', () => {
    expect(() => decodeCardOtpEligibility('{"response":true}')).toThrow(
      RazorpayCustomUIError
    );
    expect(() => decodeCardOtpSubmit('{"success":true}')).toThrow(
      RazorpayCustomUIError
    );
  });

  test('rejects malformed native discovery envelopes', () => {
    expect(() => decodeUpiApps('{"data":[]}')).toThrow(RazorpayCustomUIError);
    expect(() => decodePaymentMethods('[]')).toThrow(RazorpayCustomUIError);
    expect(() => decodeCardValidation('{"isValid":"yes"}')).toThrow(
      RazorpayCustomUIError
    );
  });

  test('validates the native-redacted payment fixture without filtering it again', () => {
    expect(decodePaymentSuccess(paymentSuccessRedactedFixture)).toEqual({
      data: {
        method: 'upi',
        status: 'captured',
        events: [
          { status: 'authorized', metadata: { status: 'verified' } },
          [{ reason: 'declined' }],
        ],
        metadata: { status: 'authorized' },
      },
      razorpayOrderId: 'order_123',
      razorpayPaymentId: 'pay_123',
      razorpaySignature: 'signature_secret',
    });
  });

  test('preserves only JSON-safe Android native error details', () => {
    expect(
      toAndroidRazorpayCustomUIError({
        code: 'E_PAYMENT_FAILED',
        message: 'Payment failed.',
        userInfo: {
          sdkCode: 5,
          data: {
            events: [{ status: 'declined' }],
            reason: 'declined',
          },
        },
      })
    ).toMatchObject({
      code: 'E_PAYMENT_FAILED',
      details: {
        sdkCode: 5,
        data: {
          events: [{ status: 'declined' }],
          reason: 'declined',
        },
      },
    });

    expect(
      toAndroidRazorpayCustomUIError({
        code: 'E_SDK',
        message: 'Invalid details.',
        userInfo: {
          sdkCode: 5,
          data: { status: 'declined' },
          unexpected: 'must not cross',
        },
      }).details
    ).toBeUndefined();
  });

  test('rejects malformed Android PaymentData envelopes', () => {
    expect(() => decodePaymentSuccess('{"paymentId":"pay_123"}')).toThrow(
      RazorpayCustomUIError
    );
    expect(() =>
      decodePaymentSuccess('{"paymentId":"pay_123","data":[]}')
    ).toThrow(RazorpayCustomUIError);
    expect(() =>
      decodePaymentSuccess(
        '{"paymentId":"pay_123","orderId":123,"signature":true,"data":{}}'
      )
    ).toThrow(RazorpayCustomUIError);
  });
});
