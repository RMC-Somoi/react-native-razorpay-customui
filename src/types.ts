export type JsonPrimitive = boolean | number | string | null;
export type JsonValue =
  JsonPrimitive | JsonValue[] | { [key: string]: JsonValue };
export type JsonObject = { [key: string]: JsonValue };

export interface RazorpayCustomUIConfig {
  /** Razorpay Key ID. Never put a Key Secret in a mobile application. */
  keyId: string;
}

export interface NativeSdkVersions {
  android: string | null;
  ios: string | null;
}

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

export type PaymentMethod = 'card' | 'emi' | 'netbanking' | 'upi' | 'wallet';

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
  data: JsonObject;
}

export interface RazorpayCustomUIClient {
  readonly sdk: {
    getVersions(): Promise<NativeSdkVersions>;
  };
  readonly paymentMethods: {
    get(options?: PaymentMethodsOptions): Promise<PaymentMethods>;
  };
  readonly upi: {
    getApps(options?: UpiAppsOptions): Promise<UpiApp[]>;
  };
  readonly cards: {
    validate(cardNumber: string): Promise<CardValidation>;
  };
  readonly payments: {
    submit(request: PaymentRequest): Promise<PaymentSuccess>;
  };
}

export type RazorpayCustomUIErrorCode =
  | 'E_BUSY'
  | 'E_CANCELLED'
  | 'E_INVALID_ARGUMENT'
  | 'E_NOT_IMPLEMENTED'
  | 'E_PAYMENT_FAILED'
  | 'E_SDK'
  | 'E_UNAVAILABLE';

export class RazorpayCustomUIError extends Error {
  readonly code: RazorpayCustomUIErrorCode;
  readonly details?: JsonObject;

  constructor(
    code: RazorpayCustomUIErrorCode,
    message: string,
    details?: JsonObject
  ) {
    super(message);
    this.name = 'RazorpayCustomUIError';
    this.code = code;
    this.details = details;
  }
}
