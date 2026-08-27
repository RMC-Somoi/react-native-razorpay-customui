import type { AssetLogo, JsonObject } from '../types';
import { RazorpayCustomUIError } from '../types';
import { invalidResponse, requireJsonObject } from './response';

export type AssetLogoField = 'bankCode' | 'walletName';

export function serializeAssetLogoRequest(
  identifier: string,
  field: AssetLogoField
): JsonObject {
  if (typeof identifier !== 'string' || identifier.trim().length === 0) {
    throw new RazorpayCustomUIError(
      'E_INVALID_ARGUMENT',
      `${field} must not be empty.`
    );
  }
  return { [field]: identifier };
}

export function decodeLogoUrlObject(value: unknown): AssetLogo {
  const response = requireJsonObject(value, 'asset logo');
  const url = response.url;
  if (url === null) return { url: null };
  if (typeof url !== 'string' || url.trim().length === 0) {
    throw invalidResponse('asset logo');
  }
  return { url };
}
