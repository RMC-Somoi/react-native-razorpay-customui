import type {
  AssetLogo,
  CardOtpActionResult,
  CardOtpEligibility,
  CardOtpTerminalResult,
  CardValidation,
  NativeSdkVersions,
  PaymentMethods,
  PaymentSuccess,
  RecommendationsResult,
  SubscriptionAmount,
  UpiApp,
  UpiTurboDataResult,
  UpiTurboSuccess,
  UpiVpaValidation,
} from '../types';
import {
  decodeCardOtpActionFromBoolean,
  decodeCardOtpEligibilityFromBoolean,
  decodeCardValidationObject,
} from './cards';
import { decodeLogoUrlObject } from './assets';
import { decodePaymentMethodsObject } from './discovery';
import { operations } from './index';
import { decodePaymentSuccessEnvelope } from './payments';
import {
  decodeJson,
  invalidResponse,
  readRequiredString,
  requireJsonObject,
} from './response';
import { decodeRecommendationsObject } from './recommendations';
import { decodeSubscriptionAmountObject } from './subscriptions';
import { decodeUpiVpaValidationObject } from './upi';
import {
  decodeUpiTurboDataObject,
  decodeUpiTurboSuccessObject,
} from './upiTurbo';

export function decodePaymentMethods(json: string): PaymentMethods {
  return decodeJson(
    json,
    operations.paymentMethodsGet,
    decodePaymentMethodsObject
  );
}

export function decodeSdkVersions(json: string): NativeSdkVersions {
  return decodeJson(json, operations.sdkVersions, (value) => {
    const response = requireJsonObject(value, 'iOS SDK versions');
    const ios = readRequiredString(response, 'ios', 'iOS SDK versions');
    if (response.android !== null) throw invalidResponse('iOS SDK versions');
    return { android: null, ios };
  });
}

export function decodeUpiApps(json: string): UpiApp[] {
  return decodeJson(json, operations.upiAppsGet, (response) => {
    if (!Array.isArray(response)) throw invalidResponse('UPI apps');

    return response.map((value) => {
      const raw = requireJsonObject(value, 'iOS UPI app');
      const name = readRequiredString(raw, 'appName', 'iOS UPI app');
      const packageName = readRequiredString(raw, 'shortcode', 'iOS UPI app');
      const uriScheme = readRequiredString(raw, 'uriScheme', 'iOS UPI app');
      return { name, packageName, uriScheme, raw };
    });
  });
}

export function decodeUpiVpaValidation(json: string): UpiVpaValidation {
  return decodeJson(
    json,
    operations.upiValidateVpa,
    decodeUpiVpaValidationObject
  );
}

export function decodeRecommendations(json: string): RecommendationsResult {
  return decodeJson(
    json,
    operations.recommendationsGet,
    decodeRecommendationsObject
  );
}

export function decodeSubscriptionAmount(json: string): SubscriptionAmount {
  return decodeJson(
    json,
    operations.subscriptionsAmount,
    decodeSubscriptionAmountObject
  );
}

export function decodeLogoUrl(json: string): AssetLogo {
  return decodeJson(json, 'asset logo', decodeLogoUrlObject);
}

export function decodeUpiTurboSuccess(json: string): UpiTurboSuccess {
  return decodeJson(json, 'UPI Turbo success', decodeUpiTurboSuccessObject);
}

export function decodeUpiTurboData(json: string): UpiTurboDataResult {
  return decodeJson(json, 'UPI Turbo data', decodeUpiTurboDataObject);
}

export function decodeCardValidation(json: string): CardValidation {
  return decodeJson(json, operations.cardsValidate, decodeCardValidationObject);
}

export function decodeCardOtpEligibility(json: string): CardOtpEligibility {
  return decodeJson(json, operations.cardsOtpEligibility, (value) =>
    decodeCardOtpEligibilityFromBoolean(value, 'eligible')
  );
}

export function decodeCardOtpData(json: string): CardOtpActionResult {
  return decodeJson(json, operations.cardsOtpData, (value) =>
    decodeCardOtpActionFromBoolean(value, 'available', 'card OTP data')
  );
}

export function decodeCardOtpSubmit(json: string): CardOtpTerminalResult {
  return decodeJson(json, operations.cardsOtpSubmit, (response) => {
    if (hasPaymentId(response)) {
      return {
        payment: decodePaymentSuccessEnvelope(response),
        success: true,
      };
    }
    return decodeCardOtpActionFromBoolean(
      response,
      'success',
      'card OTP submit'
    );
  });
}

export function decodeCardOtpResend(json: string): CardOtpActionResult {
  return decodeJson(json, operations.cardsOtpResend, (value) =>
    decodeCardOtpActionFromBoolean(value, 'resent', 'card OTP resend')
  );
}

export function decodeCardOtpRedirect(json: string): CardOtpTerminalResult {
  return decodeJson(json, operations.cardsOtpRedirect, (response) => ({
    payment: decodePaymentSuccessEnvelope(response),
    success: true,
  }));
}

export function decodeCardOtpCancel(json: string): CardOtpActionResult {
  return decodeJson(json, operations.cardsOtpCancel, (value) => {
    const response = decodeCardOtpActionFromBoolean(
      value,
      'cancelled',
      'card OTP cancel'
    );
    if (!response.success) throw invalidResponse('card OTP cancel');
    return response;
  });
}

/** Decodes iOS's payment ID plus completion response dictionary. */
export function decodePaymentSuccess(json: string): PaymentSuccess {
  return decodeJson(
    json,
    operations.paymentsSubmit,
    decodePaymentSuccessEnvelope
  );
}

function hasPaymentId(value: unknown): boolean {
  return (
    value !== null &&
    typeof value === 'object' &&
    !Array.isArray(value) &&
    'paymentId' in value
  );
}
