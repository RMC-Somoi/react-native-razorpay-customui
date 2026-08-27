import { describe, expect, test } from 'vitest';

import {
  decodeCardOtpCancel,
  decodeCardOtpData,
  decodeCardOtpEligibility,
  decodeCardOtpRedirect,
  decodeCardOtpResend,
  decodeCardOtpSubmit,
  decodeCardValidation,
  decodeLogoUrl,
  decodePaymentMethods,
  decodePaymentSuccess,
  decodeRecommendations,
  decodeSdkVersions,
  decodeSubscriptionAmount,
  decodeUpiApps,
  decodeUpiTurboData,
  decodeUpiTurboSuccess,
  decodeUpiVpaValidation,
} from '../contract/ios';
import { RazorpayCustomUIError } from '../types';
import { readIOSFixture } from './nativeFixtures';

const cardOtpCancelFixture = readIOSFixture('card-otp-cancel');
const cardOtpRedirectSuccessFixture = readIOSFixture(
  'card-otp-redirect-success'
);

describe('iOS callback contract', () => {
  test('decodes the separate callback id and response dictionary', () => {
    expect(
      decodePaymentSuccess(
        JSON.stringify({
          paymentId: 'pay_123',
          orderId: 'order_123',
          signature: 'signature',
          data: {
            status: 'authorized',
          },
        })
      )
    ).toEqual({
      data: {
        status: 'authorized',
      },
      razorpayOrderId: 'order_123',
      razorpayPaymentId: 'pay_123',
      razorpaySignature: 'signature',
    });
  });

  test('does not infer typed identifiers from callback metadata', () => {
    expect(
      decodePaymentSuccess(
        JSON.stringify({
          paymentId: 'pay_123',
          data: {
            card: { cvv: '123', network: 'visa', number: '4111111111111111' },
            email: 'customer@example.com',
            razorpay_order_id: 'order_123',
            razorpay_signature: 'signature',
          },
        })
      )
    ).toEqual({
      data: {
        card: { network: 'visa' },
        razorpay_order_id: 'order_123',
      },
      razorpayPaymentId: 'pay_123',
    });
  });

  test('rejects malformed iOS payment completion envelopes', () => {
    expect(() => decodePaymentSuccess('{"paymentId":"pay_123"}')).toThrow(
      RazorpayCustomUIError
    );
    expect(() =>
      decodePaymentSuccess('{"paymentId":"pay_123","data":[]}')
    ).toThrow(RazorpayCustomUIError);
  });

  test('decodes only the pinned iOS SDK version envelope', () => {
    expect(decodeSdkVersions('{"android":null,"ios":"2.2.1"}')).toEqual({
      android: null,
      ios: '2.2.1',
    });
    for (const envelope of [
      '[]',
      '{}',
      '{"android":null,"ios":null}',
      '{"android":null,"ios":""}',
      '{"android":null,"ios":2.2}',
      '{"android":"3.10.15","ios":"2.2.1"}',
    ]) {
      expect(() => decodeSdkVersions(envelope)).toThrow(RazorpayCustomUIError);
    }
  });

  test('decodes the flat pinned 2.2.1 UPI dictionary without a wrapper', () => {
    expect(
      decodeUpiApps(
        JSON.stringify([
          {
            appName: 'PhonePe',
            shortcode: 'phonepe',
            uriScheme: 'phonepe',
          },
          {
            appName: 'Zeta Pay',
            shortcode: 'zeta_pay',
            uriScheme: 'zeta',
          },
        ])
      )
    ).toEqual([
      {
        name: 'PhonePe',
        packageName: 'phonepe',
        raw: {
          appName: 'PhonePe',
          shortcode: 'phonepe',
          uriScheme: 'phonepe',
        },
        uriScheme: 'phonepe',
      },
      {
        name: 'Zeta Pay',
        packageName: 'zeta_pay',
        raw: {
          appName: 'Zeta Pay',
          shortcode: 'zeta_pay',
          uriScheme: 'zeta',
        },
        uriScheme: 'zeta',
      },
    ]);
  });

  test('rejects the nested legacy-wrapper regression instead of guessing shapes', () => {
    expect(() =>
      decodeUpiApps(
        JSON.stringify([
          {
            appName: {
              appName: 'PhonePe',
              shortcode: 'phonepe',
              uriScheme: 'phonepe',
            },
          },
        ])
      )
    ).toThrow(RazorpayCustomUIError);
  });

  test('retains unknown payment methods and decodes card metadata', () => {
    const raw = {
      card: true,
      experimental_method: { enabled: true },
      upi: true,
    };
    expect(decodePaymentMethods(JSON.stringify(raw))).toEqual({
      card: true,
      raw,
      upi: true,
    });
    expect(
      decodeCardValidation(
        JSON.stringify({
          expectedLength: 16,
          isValid: false,
          network: 'mastercard',
        })
      )
    ).toEqual({
      expectedLength: 16,
      isValid: false,
      network: 'mastercard',
    });
  });

  test('decodes iOS extended native capability envelopes', () => {
    expect(
      decodeUpiVpaValidation('{"isValid":true,"data":{"vpa":"ok"}}')
    ).toEqual({
      data: { vpa: 'ok' },
      isValid: true,
    });
    expect(decodeRecommendations('{"data":{"instrument":"card"}}')).toEqual({
      data: { instrument: 'card' },
    });
    expect(decodeSubscriptionAmount('{"amount":"12500"}')).toEqual({
      amount: '12500',
    });
    expect(decodeLogoUrl('{"url":"https://cdn.example/logo.png"}')).toEqual({
      url: 'https://cdn.example/logo.png',
    });
    expect(decodeLogoUrl('{"url":null}')).toEqual({ url: null });
    expect(
      decodePaymentSuccess(
        JSON.stringify({
          data: { method: 'cred', razorpay_order_id: 'order_123' },
          orderId: 'order_123',
          paymentId: 'pay_cred',
        })
      )
    ).toEqual({
      data: { method: 'cred', razorpay_order_id: 'order_123' },
      razorpayOrderId: 'order_123',
      razorpayPaymentId: 'pay_cred',
    });
  });

  test('rejects malformed iOS extended native envelopes', () => {
    expect(() => decodeUpiVpaValidation('{"data":{}}')).toThrow(
      RazorpayCustomUIError
    );
    expect(() => decodeRecommendations('{"data":[]}')).toThrow(
      RazorpayCustomUIError
    );
    expect(() => decodeSubscriptionAmount('{"amount":12500}')).toThrow(
      RazorpayCustomUIError
    );
    expect(() => decodeLogoUrl('{"url":""}')).toThrow(RazorpayCustomUIError);
  });

  test('decodes shared iOS UPI Turbo semantic envelopes', () => {
    expect(decodeUpiTurboSuccess('{"success":true}')).toEqual({
      success: true,
    });
    expect(decodeUpiTurboData('{"data":{"status":"linked"}}')).toEqual({
      data: { status: 'linked' },
    });
  });

  test('rejects malformed iOS UPI Turbo semantic envelopes', () => {
    expect(() => decodeUpiTurboSuccess('{"success":false}')).toThrow(
      RazorpayCustomUIError
    );
    expect(() => decodeUpiTurboData('{"data":[]}')).toThrow(
      RazorpayCustomUIError
    );
  });

  test('decodes iOS OTP callback envelopes without Android callback keys', () => {
    expect(decodeCardOtpEligibility('{"eligible":true}')).toEqual({
      isEligible: true,
    });
    expect(decodeCardOtpData('{"available":true}')).toEqual({
      success: true,
    });
    expect(decodeCardOtpResend('{"resent":true}')).toEqual({
      success: true,
    });
    expect(
      decodeCardOtpSubmit(
        JSON.stringify({
          orderId: 'order_otp',
          paymentId: 'pay_otp',
          signature: 'signature_otp',
          data: {
            razorpay_order_id: 'order_otp',
            razorpay_signature: 'signature_otp',
          },
        })
      )
    ).toEqual({
      payment: {
        data: { razorpay_order_id: 'order_otp' },
        razorpayOrderId: 'order_otp',
        razorpayPaymentId: 'pay_otp',
        razorpaySignature: 'signature_otp',
      },
      success: true,
    });
    expect(decodeCardOtpSubmit('{"success":true}')).toEqual({
      success: true,
    });
    expect(decodeCardOtpRedirect(cardOtpRedirectSuccessFixture)).toEqual({
      payment: {
        data: { method: 'card' },
        razorpayOrderId: 'order_redirect_fixture',
        razorpayPaymentId: 'pay_redirect_fixture',
        razorpaySignature: 'signature_redirect_fixture',
      },
      success: true,
    });
    expect(decodeCardOtpCancel(cardOtpCancelFixture)).toEqual({
      success: true,
    });
  });

  test('rejects malformed iOS OTP envelopes', () => {
    expect(() =>
      decodeCardOtpEligibility('{"isNativeOtpEnabled":true}')
    ).toThrow(RazorpayCustomUIError);
    expect(() => decodeCardOtpResend('{"otpResendResponse":true}')).toThrow(
      RazorpayCustomUIError
    );
    expect(() => decodeCardOtpRedirect('{"success":true}')).toThrow(
      RazorpayCustomUIError
    );
    expect(() => decodeCardOtpRedirect('{"paymentId":"","data":{}}')).toThrow(
      RazorpayCustomUIError
    );
    expect(() => decodeCardOtpCancel('{"cancelled":false}')).toThrow(
      RazorpayCustomUIError
    );
  });

  test('allows only documented callback metadata through public data', () => {
    expect(
      decodePaymentSuccess(
        JSON.stringify({
          paymentId: 'pay_123',
          data: {
            'Method': 'upi',
            'payment-id': 'pay_alias',
            'customer_contact': '9000000000',
            'upi_vpa': 'customer@bank',
            'session_token': 'session_secret',
            'cardholder_name': 'Test Customer',
            'unknown_future_field': 'must not escape',
            'card': '4111111111111111',
            'metadata': {
              status: 'authorized',
              emailAddress: 'customer@example.com',
              arbitrary: true,
            },
            'attempts': [
              { status: 'created', otpValue: '123456', privateField: 'drop' },
            ],
          },
        })
      ).data
    ).toEqual({
      'Method': 'upi',
      'payment-id': 'pay_alias',
      'metadata': { status: 'authorized' },
      'attempts': [{ status: 'created' }],
    });
  });

  test('drops scalar values supplied under callback container keys', () => {
    expect(
      decodePaymentSuccess(
        JSON.stringify({
          paymentId: 'pay_123',
          data: {
            metadata: '4111111111111111',
            attempts: ['123456', { status: 'created' }],
          },
        })
      ).data
    ).toEqual({ attempts: [{ status: 'created' }] });
  });
});
