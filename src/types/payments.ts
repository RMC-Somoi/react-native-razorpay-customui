import type { JsonObject } from './json';

export type PaymentMethod = 'card' | 'emi' | 'netbanking' | 'upi' | 'wallet';

export interface PaymentCard {
  number: string;
  expiryMonth: string;
  expiryYear: string;
  name?: string;
  cvv: string;
}

export type UpiFlow = 'collect' | 'intent';

type PaymentRequestBase = {
  amount: number | string;
  currency: string;
  orderId: string;
  contact?: string;
  email?: string;
  customerId?: string;
  recurring?: boolean;
  notes?: Record<string, string>;
  /**
   * Forward-compatible Razorpay options. Known typed fields in this request
   * win when the same native key is present here.
   */
  nativeOptions?: JsonObject;
};

type NoPaymentInstrument = {
  method?: undefined;
  bank?: never;
  card?: never;
  emiDuration?: never;
  flow?: never;
  upiAppPackageName?: never;
  vpa?: never;
  wallet?: never;
};

type CardPayment = {
  method: 'card';
  card: PaymentCard;
  bank?: never;
  emiDuration?: never;
  flow?: never;
  upiAppPackageName?: never;
  vpa?: never;
  wallet?: never;
};

type EmiPayment = {
  method: 'emi';
  card: PaymentCard;
  emiDuration: number | string;
  bank?: never;
  flow?: never;
  upiAppPackageName?: never;
  vpa?: never;
  wallet?: never;
};

type NetbankingPayment = {
  method: 'netbanking';
  bank: string;
  card?: never;
  emiDuration?: never;
  flow?: never;
  upiAppPackageName?: never;
  vpa?: never;
  wallet?: never;
};

type WalletPayment = {
  method: 'wallet';
  wallet: string;
  bank?: never;
  card?: never;
  emiDuration?: never;
  flow?: never;
  upiAppPackageName?: never;
  vpa?: never;
};

type UpiCollectPayment = {
  method: 'upi';
  flow: 'collect';
  vpa: string;
  bank?: never;
  card?: never;
  emiDuration?: never;
  upiAppPackageName?: never;
  wallet?: never;
};

type UpiIntentPayment = {
  method: 'upi';
  flow: 'intent';
  upiAppPackageName: string;
  bank?: never;
  card?: never;
  emiDuration?: never;
  vpa?: never;
  wallet?: never;
};

export type PaymentRequest = PaymentRequestBase &
  (
    | NoPaymentInstrument
    | CardPayment
    | EmiPayment
    | NetbankingPayment
    | WalletPayment
    | UpiCollectPayment
    | UpiIntentPayment
  );

export interface PaymentSuccess {
  razorpayPaymentId: string;
  razorpayOrderId?: string;
  razorpaySignature?: string;
  /** Native callback fields after recursive removal of payment credentials. */
  data: JsonObject;
}

export interface ExternalPaymentRequest {
  entityIds: string[];
  options: JsonObject;
}
