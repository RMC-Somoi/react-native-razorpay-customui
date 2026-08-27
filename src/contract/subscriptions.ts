import type { JsonObject, SubscriptionAmountRequest } from '../types';
import { RazorpayCustomUIError } from '../types';
import { readRequiredString, requireJsonObject } from './response';
import { assertJsonObjectInput, invalidArgument } from './json';

export function serializeSubscriptionAmountRequest(
  request: SubscriptionAmountRequest
): JsonObject {
  const input = assertJsonObjectInput(request, 'subscription amount request');
  if ('subscriptionId' in input) {
    assertNonEmpty(input.subscriptionId, 'subscriptionId');
    return { subscriptionId: input.subscriptionId };
  }
  if (!('options' in input)) {
    throw invalidArgument(
      'subscription amount request requires subscriptionId or options.'
    );
  }
  return {
    options: assertJsonObjectInput(input.options, 'subscription options'),
  };
}

export function decodeSubscriptionAmountObject(value: unknown): {
  amount: string;
} {
  const response = requireJsonObject(value, 'subscription amount');
  return {
    amount: readRequiredString(response, 'amount', 'subscription amount'),
  };
}

function assertNonEmpty(
  value: unknown,
  field: string
): asserts value is string {
  if (typeof value !== 'string' || value.trim().length === 0) {
    throw new RazorpayCustomUIError(
      'E_INVALID_ARGUMENT',
      `${field} must not be empty.`
    );
  }
}
