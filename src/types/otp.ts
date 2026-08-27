import type { PaymentRequest, PaymentSuccess } from './payments';

export type CardOtpEligibilityRequest = PaymentRequest;

export interface CardOtpEligibility {
  isEligible: boolean;
}

export interface CardOtpActionResult {
  success: boolean;
}

export interface CardOtpTerminalResult extends CardOtpActionResult {
  /** Present only when the native SDK supplies a verifiable payment result. */
  payment?: PaymentSuccess;
}

export interface CardOtpSubmitRequest {
  otp: string;
}
