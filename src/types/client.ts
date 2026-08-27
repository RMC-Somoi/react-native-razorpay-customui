import type { NativeSdkVersions, RazorpayCustomUIConfig } from './config';
import type {
  AssetLogo,
  CardValidation,
  CredInstallation,
  PaymentMethods,
  PaymentMethodsOptions,
  RecommendationsResult,
  SubscriptionAmount,
  SubscriptionAmountRequest,
  UpiApp,
  UpiAppsOptions,
  UpiGPayRegistration,
  UpiVpaValidation,
} from './discovery';
import type {
  CardOtpActionResult,
  CardOtpEligibility,
  CardOtpEligibilityRequest,
  CardOtpSubmitRequest,
  CardOtpTerminalResult,
} from './otp';
import type {
  ExternalPaymentRequest,
  PaymentRequest,
  PaymentSuccess,
} from './payments';
import type {
  UpiTurboAccountsAction,
  UpiTurboBalanceRequest,
  UpiTurboDataResult,
  UpiTurboInitializeRequest,
  UpiTurboMandatesAction,
  UpiTurboPinAction,
  UpiTurboSuccess,
  UpiTurboTpvAction,
  UpiTurboUpdateSessionRequest,
} from './upiTurbo';
import type { JsonObject } from './json';

export interface RazorpayCustomUIClient {
  readonly sdk: {
    getVersions(): Promise<NativeSdkVersions>;
  };
  readonly paymentMethods: {
    get(options?: PaymentMethodsOptions): Promise<PaymentMethods>;
  };
  readonly upi: {
    getApps(options?: UpiAppsOptions): Promise<UpiApp[]>;
    validateVpa(vpa: string): Promise<UpiVpaValidation>;
    isUserRegisteredOnGPay(mobileNumber: string): Promise<UpiGPayRegistration>;
  };
  readonly recommendations: {
    get(options?: JsonObject): Promise<RecommendationsResult>;
  };
  readonly subscriptions: {
    getAmount(request: SubscriptionAmountRequest): Promise<SubscriptionAmount>;
  };
  readonly assets: {
    getBankLogo(bank: string): Promise<AssetLogo>;
    getWalletLogo(wallet: string): Promise<AssetLogo>;
    getWalletSquareLogo(wallet: string): Promise<AssetLogo>;
  };
  readonly wallets: {
    isCredInstalled(): Promise<CredInstallation>;
    payWithCred(options: JsonObject): Promise<PaymentSuccess>;
    payWithAmazonPay(options: JsonObject): Promise<PaymentSuccess>;
  };
  readonly externalPayments: {
    submit(request: ExternalPaymentRequest): Promise<PaymentSuccess>;
  };
  readonly upiTurbo: {
    initialize(request: UpiTurboInitializeRequest): Promise<UpiTurboSuccess>;
    updateSession(
      request: UpiTurboUpdateSessionRequest
    ): Promise<UpiTurboSuccess>;
    readonly accounts: {
      perform(request: UpiTurboAccountsAction): Promise<UpiTurboDataResult>;
    };
    readonly balance: {
      get(request: UpiTurboBalanceRequest): Promise<UpiTurboDataResult>;
    };
    readonly pin: {
      perform(request: UpiTurboPinAction): Promise<UpiTurboDataResult>;
    };
    readonly tpv: {
      perform(request: UpiTurboTpvAction): Promise<UpiTurboDataResult>;
    };
    readonly mandates: {
      perform(request: UpiTurboMandatesAction): Promise<UpiTurboDataResult>;
    };
    readonly payments: {
      submit(options: JsonObject): Promise<PaymentSuccess>;
    };
    clear(): Promise<UpiTurboSuccess>;
    destroy(): Promise<UpiTurboSuccess>;
  };
  readonly cards: {
    validate(cardNumber: string): Promise<CardValidation>;
    readonly otp: {
      getEligibility(
        request: CardOtpEligibilityRequest
      ): Promise<CardOtpEligibility>;
      getData(): Promise<CardOtpActionResult>;
      submit(request: CardOtpSubmitRequest): Promise<CardOtpTerminalResult>;
      resend(): Promise<CardOtpActionResult>;
      redirect(): Promise<CardOtpTerminalResult>;
      cancel(): Promise<CardOtpActionResult>;
    };
  };
  readonly payments: {
    submit(request: PaymentRequest): Promise<PaymentSuccess>;
  };
}

export type { RazorpayCustomUIConfig };
