export interface RazorpayCustomUIConfig {
  /** Razorpay Key ID. Never put a Key Secret in a mobile application. */
  keyId: string;
}

export interface NativeSdkVersions {
  android: string | null;
  ios: string | null;
}
