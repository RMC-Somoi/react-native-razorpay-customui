import type { JsonObject } from './json';

export interface PaymentMethodsOptions {
  currency?: string;
  recurring?: boolean;
  /** Forward-compatible native SDK options not modeled by this version. */
  nativeOptions?: JsonObject;
}

export interface PaymentMethods {
  card?: boolean;
  emi?: boolean | JsonObject;
  netbanking?: Record<string, string>;
  upi?: boolean;
  wallet?: Record<string, boolean>;
  raw: JsonObject;
}

export interface UpiAppsOptions {
  recurring?: boolean;
}

export interface UpiApp {
  name: string;
  packageName?: string;
  uriScheme?: string;
  iconBase64?: string;
  iconUrl?: string;
  raw: JsonObject;
}

export interface CardValidation {
  isValid: boolean;
  network?: string;
  expectedLength?: number;
}

export interface UpiVpaValidation {
  isValid: boolean;
  /**
   * @deprecated Use `isValid`. Kept for source compatibility and limited to
   * non-identifying native status metadata.
   */
  data: JsonObject;
}

export interface UpiGPayRegistration {
  isRegistered: boolean;
}

export interface RecommendationsResult {
  data: JsonObject;
}

export type SubscriptionAmountRequest =
  { subscriptionId: string } | { options: JsonObject };

export interface SubscriptionAmount {
  amount: string;
}

export interface AssetLogo {
  url: string | null;
}

export interface CredInstallation {
  isInstalled: boolean;
}
