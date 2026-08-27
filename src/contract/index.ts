import type { JsonObject, RazorpayCustomUIErrorCode } from '../types';
import {
  RAZORPAY_CUSTOM_UI_ERROR_CODES,
  RazorpayCustomUIError,
} from '../types';
import { filterPublicCallbackData } from './payments';

export { serializePaymentRequest } from './payments';
export { serializePaymentMethodsOptions } from './discovery';
export { decodeJson } from './response';
export { serializeCardOtpSubmitRequest } from './cards';
export { serializeAssetLogoRequest } from './assets';
export { serializeExternalPaymentRequest } from './externalPayments';
export { serializeJsonOptionsRequest } from './json';
export { assertJsonObjectInput, assertNoServerSecretKeys } from './json';
export { serializeRecommendationsRequest } from './recommendations';
export { serializeSubscriptionAmountRequest } from './subscriptions';
export {
  serializeUpiTurboAccountsRequest,
  serializeUpiTurboInitializeRequest,
  serializeUpiTurboMandatesRequest,
  serializeUpiTurboObjectRequest,
  serializeUpiTurboPinRequest,
  serializeUpiTurboSuccessRequest,
  serializeUpiTurboTpvRequest,
} from './upiTurbo';

type NativeErrorShape = {
  code?: string;
  message?: string;
  details?: JsonObject | null;
  /** React Native exposes Promise rejection metadata under this key. */
  userInfo?: JsonObject | null;
};

export const operations = {
  sdkVersions: 'sdk.getVersions.v1',
  paymentMethodsGet: 'paymentMethods.get.v1',
  upiAppsGet: 'upi.getApps.v1',
  upiValidateVpa: 'upi.validateVpa.v1',
  upiGPayRegistered: 'upi.isUserRegisteredOnGPay.v1',
  recommendationsGet: 'recommendations.get.v1',
  subscriptionsAmount: 'subscriptions.getAmount.v1',
  assetsBankLogo: 'assets.getBankLogo.v1',
  assetsWalletLogo: 'assets.getWalletLogo.v1',
  assetsWalletSquareLogo: 'assets.getWalletSquareLogo.v1',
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
  cardsValidate: 'cards.validate.v1',
  cardsOtpEligibility: 'cards.otp.checkEligibility.v1',
  cardsOtpData: 'cards.otp.getData.v1',
  cardsOtpSubmit: 'cards.otp.submit.v1',
  cardsOtpResend: 'cards.otp.resend.v1',
  cardsOtpRedirect: 'cards.otp.redirect.v1',
  cardsOtpCancel: 'cards.otp.cancel.v1',
  paymentsSubmit: 'payments.submit.v1',
} as const;

export function assertNonEmpty(value: unknown, field: string): void {
  if (typeof value !== 'string' || value.trim().length === 0) {
    throw new RazorpayCustomUIError(
      'E_INVALID_ARGUMENT',
      `${field} must not be empty.`
    );
  }
}

export function toRazorpayCustomUIError(error: unknown): RazorpayCustomUIError {
  if (error instanceof RazorpayCustomUIError) return error;
  const native = error as NativeErrorShape | null;
  const code = isKnownErrorCode(native?.code) ? native.code : 'E_SDK';
  const details = native?.details ?? native?.userInfo;
  return new RazorpayCustomUIError(
    code,
    native?.message || 'Razorpay could not complete the operation.',
    isJsonObject(details) ? filterPublicCallbackData(details) : undefined
  );
}

function isJsonObject(value: unknown): value is JsonObject {
  return value !== null && typeof value === 'object' && !Array.isArray(value);
}

function isKnownErrorCode(
  code: string | undefined
): code is RazorpayCustomUIErrorCode {
  return (
    typeof code === 'string' &&
    RAZORPAY_CUSTOM_UI_ERROR_CODES.has(code as RazorpayCustomUIErrorCode)
  );
}
