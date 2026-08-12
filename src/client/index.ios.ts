import { decodePaymentSuccess } from '../contract/ios';
import type { RazorpayCustomUIClient, RazorpayCustomUIConfig } from '../types';
import { createNativeClient } from './shared';

export function createRazorpayCustomUI(
  config: RazorpayCustomUIConfig
): RazorpayCustomUIClient {
  return createNativeClient(config, { decodePaymentSuccess });
}
