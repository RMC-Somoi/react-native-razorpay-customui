import NativeRazorpayCustomUI from '../NativeRazorpayCustomUI';
import {
  assertNonEmpty,
  assertJsonObjectInput,
  assertNoServerSecretKeys,
  operations,
  serializeAssetLogoRequest,
  serializeCardOtpSubmitRequest,
  serializeExternalPaymentRequest,
  serializeJsonOptionsRequest,
  serializePaymentRequest,
  serializeRecommendationsRequest,
  serializeSubscriptionAmountRequest,
  serializeUpiTurboAccountsRequest,
  serializeUpiTurboInitializeRequest,
  serializeUpiTurboMandatesRequest,
  serializeUpiTurboObjectRequest,
  serializeUpiTurboPinRequest,
  serializeUpiTurboSuccessRequest,
  serializeUpiTurboTpvRequest,
  toRazorpayCustomUIError,
} from '../contract';
import type {
  AssetLogo,
  CardOtpActionResult,
  CardOtpEligibility,
  CardOtpTerminalResult,
  CardValidation,
  CredInstallation,
  ExternalPaymentRequest,
  JsonObject,
  NativeSdkVersions,
  PaymentMethods,
  PaymentSuccess,
  RecommendationsResult,
  SubscriptionAmount,
  RazorpayCustomUIClient,
  RazorpayCustomUIConfig,
  UpiApp,
  UpiGPayRegistration,
  UpiTurboDataResult,
  UpiTurboSuccess,
  UpiVpaValidation,
} from '../types';
import { RazorpayCustomUIError } from '../types';

type PlatformContract = {
  decodeCardOtpCancel(json: string): CardOtpActionResult;
  decodeCardOtpData(json: string): CardOtpActionResult;
  decodeCardOtpEligibility(json: string): CardOtpEligibility;
  decodeCardOtpRedirect(json: string): CardOtpTerminalResult;
  decodeCardOtpResend(json: string): CardOtpActionResult;
  decodeCardOtpSubmit(json: string): CardOtpTerminalResult;
  decodeCardValidation(json: string): CardValidation;
  decodeCredInstalled?(json: string): CredInstallation;
  decodeCredPaymentSuccess?(json: string): PaymentSuccess;
  decodeExternalPaymentSuccess?(json: string): PaymentSuccess;
  decodeLogoUrl(json: string): AssetLogo;
  decodePaymentMethods(json: string): PaymentMethods;
  decodePaymentSuccess(json: string): PaymentSuccess;
  decodeRecommendations(json: string): RecommendationsResult;
  decodeSdkVersions(json: string): NativeSdkVersions;
  decodeSubscriptionAmount(json: string): SubscriptionAmount;
  supportsSubscriptionOptions?: boolean;
  decodeUpiApps(json: string): UpiApp[];
  decodeUpiGPayRegistration?(json: string): UpiGPayRegistration;
  decodeUpiTurboData(json: string): UpiTurboDataResult;
  decodeUpiTurboSuccess(json: string): UpiTurboSuccess;
  decodeUpiVpaValidation(json: string): UpiVpaValidation;
};

async function invoke(operation: string, payload: JsonObject): Promise<string> {
  const safePayload = assertJsonObjectInput(payload, 'request');
  assertNoServerSecretKeys(safePayload);
  try {
    return await NativeRazorpayCustomUI.invoke(
      operation,
      JSON.stringify(safePayload)
    );
  } catch (error) {
    throw toRazorpayCustomUIError(error);
  }
}

function rejectUnavailable(capability: string): Promise<never> {
  return Promise.reject(
    new RazorpayCustomUIError(
      'E_UNAVAILABLE',
      `${capability} is not available on this platform.`
    )
  );
}

export function createNativeClient(
  config: RazorpayCustomUIConfig,
  platform: PlatformContract
): RazorpayCustomUIClient {
  assertNonEmpty(config?.keyId, 'keyId');
  const withKey = (payload: JsonObject = {}): JsonObject => ({
    ...payload,
    keyId: config.keyId,
  });

  return {
    sdk: {
      async getVersions() {
        const json = await invoke(operations.sdkVersions, {});
        return platform.decodeSdkVersions(json);
      },
    },
    paymentMethods: {
      async get(options = {}) {
        const { nativeOptions, ...typedOptions } = assertJsonObjectInput(
          options,
          'payment method options'
        );
        const json = await invoke(
          operations.paymentMethodsGet,
          withKey({
            ...(nativeOptions === undefined
              ? {}
              : assertJsonObjectInput(nativeOptions, 'nativeOptions')),
            ...typedOptions,
          })
        );
        return platform.decodePaymentMethods(json);
      },
    },
    upi: {
      async getApps(options = {}) {
        const input = assertJsonObjectInput(options, 'UPI app options');
        const payload: JsonObject = {};
        if (input.recurring !== undefined) {
          if (typeof input.recurring !== 'boolean') {
            throw new RazorpayCustomUIError(
              'E_INVALID_ARGUMENT',
              'recurring must be a boolean.'
            );
          }
          payload.recurring = input.recurring;
        }
        const json = await invoke(operations.upiAppsGet, withKey(payload));
        return platform.decodeUpiApps(json);
      },
      async validateVpa(vpa) {
        assertNonEmpty(vpa, 'vpa');
        const json = await invoke(operations.upiValidateVpa, withKey({ vpa }));
        return platform.decodeUpiVpaValidation(json);
      },
      async isUserRegisteredOnGPay(mobileNumber) {
        assertNonEmpty(mobileNumber, 'mobileNumber');
        if (!platform.decodeUpiGPayRegistration) {
          return rejectUnavailable('GPay registration lookup');
        }
        const json = await invoke(
          operations.upiGPayRegistered,
          withKey({ mobileNumber })
        );
        return platform.decodeUpiGPayRegistration(json);
      },
    },
    recommendations: {
      async get(options = {}) {
        const json = await invoke(
          operations.recommendationsGet,
          withKey(serializeRecommendationsRequest(options))
        );
        return platform.decodeRecommendations(json);
      },
    },
    subscriptions: {
      async getAmount(request) {
        const payload = serializeSubscriptionAmountRequest(request);
        if ('options' in payload && !platform.supportsSubscriptionOptions) {
          return rejectUnavailable('subscription amount options lookup');
        }
        const json = await invoke(
          operations.subscriptionsAmount,
          withKey(payload)
        );
        return platform.decodeSubscriptionAmount(json);
      },
    },
    assets: {
      async getBankLogo(bank) {
        const json = await invoke(
          operations.assetsBankLogo,
          withKey(serializeAssetLogoRequest(bank, 'bankCode'))
        );
        return platform.decodeLogoUrl(json);
      },
      async getWalletLogo(wallet) {
        const json = await invoke(
          operations.assetsWalletLogo,
          withKey(serializeAssetLogoRequest(wallet, 'walletName'))
        );
        return platform.decodeLogoUrl(json);
      },
      async getWalletSquareLogo(wallet) {
        const json = await invoke(
          operations.assetsWalletSquareLogo,
          withKey(serializeAssetLogoRequest(wallet, 'walletName'))
        );
        return platform.decodeLogoUrl(json);
      },
    },
    wallets: {
      async isCredInstalled() {
        if (!platform.decodeCredInstalled) {
          return rejectUnavailable('CRED installation lookup');
        }
        const json = await invoke(operations.walletsCredInstalled, withKey());
        return platform.decodeCredInstalled(json);
      },
      async payWithCred(options) {
        if (!platform.decodeCredPaymentSuccess) {
          return rejectUnavailable('CRED payment');
        }
        const json = await invoke(
          operations.walletsPayWithCred,
          withKey({ options })
        );
        return platform.decodeCredPaymentSuccess(json);
      },
      async payWithAmazonPay(options) {
        const json = await invoke(
          operations.walletsPayWithAmazonPay,
          withKey(serializeJsonOptionsRequest(options))
        );
        return platform.decodePaymentSuccess(json);
      },
    },
    externalPayments: {
      async submit(request: ExternalPaymentRequest) {
        const payload = serializeExternalPaymentRequest(request);
        if (!platform.decodeExternalPaymentSuccess) {
          return rejectUnavailable('external payments');
        }
        const json = await invoke(
          operations.externalPaymentsSubmit,
          withKey(payload)
        );
        return platform.decodeExternalPaymentSuccess(json);
      },
    },
    upiTurbo: {
      async initialize(request) {
        const json = await invoke(
          operations.upiTurboInitialize,
          withKey(serializeUpiTurboInitializeRequest(request))
        );
        return platform.decodeUpiTurboSuccess(json);
      },
      async updateSession(request) {
        const json = await invoke(
          operations.upiTurboUpdateSession,
          withKey(serializeUpiTurboSuccessRequest(request))
        );
        return platform.decodeUpiTurboSuccess(json);
      },
      accounts: {
        async perform(request) {
          const json = await invoke(
            operations.upiTurboAccounts,
            withKey(serializeUpiTurboAccountsRequest(request))
          );
          return platform.decodeUpiTurboData(json);
        },
      },
      balance: {
        async get(request) {
          const json = await invoke(
            operations.upiTurboBalance,
            withKey(serializeUpiTurboObjectRequest(request, 'account'))
          );
          return platform.decodeUpiTurboData(json);
        },
      },
      pin: {
        async perform(request) {
          const json = await invoke(
            operations.upiTurboPin,
            withKey(serializeUpiTurboPinRequest(request))
          );
          return platform.decodeUpiTurboData(json);
        },
      },
      tpv: {
        async perform(request) {
          const json = await invoke(
            operations.upiTurboTpv,
            withKey(serializeUpiTurboTpvRequest(request))
          );
          return platform.decodeUpiTurboData(json);
        },
      },
      mandates: {
        async perform(request) {
          const json = await invoke(
            operations.upiTurboMandates,
            withKey(serializeUpiTurboMandatesRequest(request))
          );
          return platform.decodeUpiTurboData(json);
        },
      },
      payments: {
        async submit(options) {
          const json = await invoke(
            operations.upiTurboPaymentsSubmit,
            withKey(serializeJsonOptionsRequest(options))
          );
          return platform.decodePaymentSuccess(json);
        },
      },
      async clear() {
        const json = await invoke(operations.upiTurboClear, withKey());
        return platform.decodeUpiTurboSuccess(json);
      },
      async destroy() {
        const json = await invoke(operations.upiTurboDestroy, withKey());
        return platform.decodeUpiTurboSuccess(json);
      },
    },
    cards: {
      async validate(cardNumber) {
        assertNonEmpty(cardNumber, 'cardNumber');
        const json = await invoke(
          operations.cardsValidate,
          withKey({ cardNumber })
        );
        return platform.decodeCardValidation(json);
      },
      otp: {
        async getEligibility(request) {
          const json = await invoke(
            operations.cardsOtpEligibility,
            withKey({ options: serializePaymentRequest(request) })
          );
          return platform.decodeCardOtpEligibility(json);
        },
        async getData() {
          const json = await invoke(operations.cardsOtpData, withKey());
          return platform.decodeCardOtpData(json);
        },
        async submit(request) {
          const json = await invoke(
            operations.cardsOtpSubmit,
            withKey(serializeCardOtpSubmitRequest(request))
          );
          return platform.decodeCardOtpSubmit(json);
        },
        async resend() {
          const json = await invoke(operations.cardsOtpResend, withKey());
          return platform.decodeCardOtpResend(json);
        },
        async redirect() {
          const json = await invoke(operations.cardsOtpRedirect, withKey());
          return platform.decodeCardOtpRedirect(json);
        },
        async cancel() {
          const json = await invoke(operations.cardsOtpCancel, withKey());
          return platform.decodeCardOtpCancel(json);
        },
      },
    },
    payments: {
      async submit(request) {
        const json = await invoke(
          operations.paymentsSubmit,
          withKey({ options: serializePaymentRequest(request) })
        );
        return platform.decodePaymentSuccess(json);
      },
    },
  };
}
