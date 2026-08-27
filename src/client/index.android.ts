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
  decodeUpiApps,
  decodeUpiGPayRegistration,
  decodeUpiTurboData,
  decodeUpiTurboSuccess,
  decodeUpiVpaValidation,
} from '../contract/android';
import type { RazorpayCustomUIClient, RazorpayCustomUIConfig } from '../types';
import { toAndroidRazorpayCustomUIError } from '../contract';
import { createNativeClient } from './shared';

export function createRazorpayCustomUI(
  config: RazorpayCustomUIConfig
): RazorpayCustomUIClient {
  return createNativeClient(config, {
    convertNativeError: toAndroidRazorpayCustomUIError,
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
    decodeUpiApps,
    decodeUpiGPayRegistration,
    decodeUpiTurboData,
    decodeUpiTurboSuccess,
    decodeUpiVpaValidation,
  });
}
