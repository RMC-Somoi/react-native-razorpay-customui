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
import type { RazorpayCustomUIClient, RazorpayCustomUIConfig } from '../types';
import { toRazorpayCustomUIError } from '../contract';
import { createNativeClient } from './shared';

export function createRazorpayCustomUI(
  config: RazorpayCustomUIConfig
): RazorpayCustomUIClient {
  return createNativeClient(config, {
    convertNativeError: toRazorpayCustomUIError,
    decodeCardOtpCancel,
    decodeCardOtpData,
    decodeCardOtpEligibility,
    decodeCardOtpRedirect,
    decodeCardOtpResend,
    decodeCardOtpSubmit,
    decodeCardValidation,
    decodeCredPaymentSuccess: decodePaymentSuccess,
    decodeExternalPaymentSuccess: decodePaymentSuccess,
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
    supportsSubscriptionOptions: true,
  });
}
