import type {
  AssetLogo,
  CardOtpActionResult,
  CardOtpEligibility,
  CardValidation,
  CredInstallation,
  NativeSdkVersions,
  PaymentMethods,
  PaymentSuccess,
  RecommendationsResult,
  SubscriptionAmount,
  UpiApp,
  UpiGPayRegistration,
  UpiTurboDataResult,
  UpiTurboSuccess,
  UpiVpaValidation,
} from '../types';
import {
  decodeCardOtpActionFromBoolean,
  decodeCardOtpEligibilityFromBoolean,
  decodeCardOtpSubmitFromAndroid,
  decodeCardValidationObject,
} from './cards';
import { decodePaymentMethodsObject } from './discovery';
import { operations } from './index';
import { decodeAndroidPaymentSuccessEnvelope } from './payments';
import {
  decodeJson,
  invalidResponse,
  readOptionalString,
  readRequiredString,
  requireJsonObject,
} from './response';
import { decodeLogoUrlObject } from './assets';
import { decodeRecommendationsObject } from './recommendations';
import { decodeSubscriptionAmountObject } from './subscriptions';
import {
  decodeAndroidUpiVpaValidationObject,
  decodeUpiGPayRegistrationObject,
} from './upi';
import {
  decodeUpiTurboDataObject,
  decodeUpiTurboSuccessObject,
} from './upiTurbo';
import { decodeCredInstalledObject } from './wallets';

export function decodePaymentMethods(json: string): PaymentMethods {
  return decodeJson(
    json,
    operations.paymentMethodsGet,
    decodePaymentMethodsObject
  );
}

export function decodeSdkVersions(json: string): NativeSdkVersions {
  return decodeJson(json, operations.sdkVersions, (value) => {
    const response = requireJsonObject(value, 'Android SDK versions');
    const android = readRequiredString(
      response,
      'android',
      'Android SDK versions'
    );
    if (response.ios !== null) throw invalidResponse('Android SDK versions');
    return { android, ios: null };
  });
}

export function decodeUpiApps(json: string): UpiApp[] {
  return decodeJson(json, operations.upiAppsGet, (response) => {
    if (!Array.isArray(response)) throw invalidResponse('UPI apps');

    return response.map((value) => {
      const raw = requireJsonObject(value, 'Android UPI app');
      const name = readRequiredString(raw, 'appName', 'Android UPI app');
      const packageName = readRequiredString(
        raw,
        'packageName',
        'Android UPI app'
      );
      const iconBase64 = readOptionalString(
        raw,
        'iconBase64',
        'Android UPI app'
      );
      const iconUrl = readOptionalString(raw, 'appLogo', 'Android UPI app');
      return {
        name,
        packageName,
        ...(iconBase64 ? { iconBase64 } : {}),
        ...(iconUrl ? { iconUrl } : {}),
        raw,
      };
    });
  });
}

export function decodeUpiVpaValidation(json: string): UpiVpaValidation {
  return decodeJson(
    json,
    operations.upiValidateVpa,
    decodeAndroidUpiVpaValidationObject
  );
}

export function decodeUpiGPayRegistration(json: string): UpiGPayRegistration {
  return decodeJson(
    json,
    operations.upiGPayRegistered,
    decodeUpiGPayRegistrationObject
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

export function decodeCredInstalled(json: string): CredInstallation {
  return decodeJson(
    json,
    operations.walletsCredInstalled,
    decodeCredInstalledObject
  );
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
    decodeCardOtpEligibilityFromBoolean(value, 'isNativeOtpEnabled')
  );
}

export function decodeCardOtpData(json: string): CardOtpActionResult {
  return decodeJson(json, operations.cardsOtpData, (value) =>
    decodeCardOtpActionFromBoolean(
      value,
      'otpGenerateResponse',
      'card OTP data'
    )
  );
}

export function decodeCardOtpSubmit(json: string): CardOtpActionResult {
  return decodeJson(
    json,
    operations.cardsOtpSubmit,
    decodeCardOtpSubmitFromAndroid
  );
}

export function decodeCardOtpResend(json: string): CardOtpActionResult {
  return decodeJson(json, operations.cardsOtpResend, (value) =>
    decodeCardOtpActionFromBoolean(
      value,
      'otpResendResponse',
      'card OTP resend'
    )
  );
}

export function decodeCardOtpRedirect(json: string): CardOtpActionResult {
  return decodeJson(json, operations.cardsOtpRedirect, (value) =>
    decodeCardOtpActionFromBoolean(value, 'success', 'card OTP redirect')
  );
}

export function decodeCardOtpCancel(json: string): CardOtpActionResult {
  return decodeJson(json, operations.cardsOtpCancel, (value) =>
    decodeCardOtpActionFromBoolean(value, 'success', 'card OTP cancel')
  );
}

/** Decodes the envelope built from Android's PaymentData accessors. */
export function decodePaymentSuccess(json: string): PaymentSuccess {
  return decodeJson(
    json,
    operations.paymentsSubmit,
    decodeAndroidPaymentSuccessEnvelope
  );
}
