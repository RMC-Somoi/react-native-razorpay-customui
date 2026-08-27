import type { JsonObject } from './json';

export type PaymentMethod = 'card' | 'emi' | 'netbanking' | 'upi' | 'wallet';

export interface PaymentCard {
  number: string;
  expiryMonth: string;
  expiryYear: string;
  name?: string;
  cvv?: string;
}

export type UpiFlow = 'collect' | 'intent';

export interface PaymentRequest {
  amount: number | string;
  currency: string;
  orderId: string;
  method?: PaymentMethod;
  contact?: string;
  email?: string;
  customerId?: string;
  recurring?: boolean;
  notes?: Record<string, string>;
  card?: PaymentCard;
  bank?: string;
  wallet?: string;
  flow?: UpiFlow;
  upiAppPackageName?: string;
  vpa?: string;
  emiDuration?: number | string;
  /**
   * Forward-compatible Razorpay options. Known typed fields above win when the
   * same native key is present here.
   */
  nativeOptions?: JsonObject;
}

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
