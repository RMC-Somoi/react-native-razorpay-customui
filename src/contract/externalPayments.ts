import type { ExternalPaymentRequest, JsonObject } from '../types';
import { assertJsonObjectInput, invalidArgument } from './json';

export function serializeExternalPaymentRequest(
  request: ExternalPaymentRequest
): JsonObject {
  const input = assertJsonObjectInput(request, 'external payment request');
  if (!Array.isArray(input.entityIds) || input.entityIds.length === 0) {
    throw invalidArgument('entityIds must contain at least one entity id.');
  }
  const entityIds = input.entityIds.map((entityId, index) => {
    if (typeof entityId !== 'string' || entityId.trim().length === 0) {
      throw invalidArgument(`entityIds[${index}] must not be empty.`);
    }
    return entityId;
  });
  return {
    entityIds,
    options: assertJsonObjectInput(input.options, 'options'),
  };
}
