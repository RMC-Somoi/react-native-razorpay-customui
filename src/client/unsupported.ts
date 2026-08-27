import { assertNonEmpty } from '../contract';
import { RazorpayCustomUIError } from '../types';
import type { RazorpayCustomUIClient, RazorpayCustomUIConfig } from '../types';

export function createRazorpayCustomUI(
  config: RazorpayCustomUIConfig
): RazorpayCustomUIClient {
  assertNonEmpty(config?.keyId, 'keyId');

  const unavailable = async (): Promise<never> => {
    throw new RazorpayCustomUIError(
      'E_UNAVAILABLE',
      'Razorpay Custom UI is only available on Android and iOS.'
    );
  };

  return {
    sdk: { getVersions: unavailable },
    paymentMethods: { get: unavailable },
    upi: {
      getApps: unavailable,
      validateVpa: unavailable,
      isUserRegisteredOnGPay: unavailable,
    },
    recommendations: { get: unavailable },
    subscriptions: { getAmount: unavailable },
    assets: {
      getBankLogo: unavailable,
      getWalletLogo: unavailable,
      getWalletSquareLogo: unavailable,
    },
    wallets: {
      isCredInstalled: unavailable,
      payWithCred: unavailable,
      payWithAmazonPay: unavailable,
    },
    externalPayments: {
      submit: unavailable,
    },
    upiTurbo: {
      initialize: unavailable,
      updateSession: unavailable,
      accounts: { perform: unavailable },
      balance: { get: unavailable },
      pin: { perform: unavailable },
      tpv: { perform: unavailable },
      mandates: { perform: unavailable },
      payments: { submit: unavailable },
      clear: unavailable,
      destroy: unavailable,
    },
    cards: {
      validate: unavailable,
      otp: {
        getEligibility: unavailable,
        getData: unavailable,
        submit: unavailable,
        resend: unavailable,
        redirect: unavailable,
        cancel: unavailable,
      },
    },
    payments: { submit: unavailable },
  };
}
