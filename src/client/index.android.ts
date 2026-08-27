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
import { createNativeClient } from './shared';

export function createRazorpayCustomUI(
  config: RazorpayCustomUIConfig
): RazorpayCustomUIClient {
  return createNativeClient(config, {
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
