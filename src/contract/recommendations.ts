import type { JsonObject, RecommendationsResult } from '../types';
import { requireJsonObject } from './response';
import { assertJsonObjectInput } from './json';

export function serializeRecommendationsRequest(options: JsonObject = {}): {
  options: JsonObject;
} {
  return { options: assertJsonObjectInput(options, 'recommendation options') };
}

export function decodeRecommendationsObject(
  value: unknown
): RecommendationsResult {
  const response = requireJsonObject(value, 'recommendations');
  return { data: requireJsonObject(response.data, 'recommendations') };
}
