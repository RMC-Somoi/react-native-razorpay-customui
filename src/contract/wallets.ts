import type { CredInstallation } from '../types';
import { invalidResponse, requireJsonObject } from './response';

export function decodeCredInstalledObject(value: unknown): CredInstallation {
  const response = requireJsonObject(value, 'CRED installation');
  if (typeof response.isInstalled !== 'boolean') {
    throw invalidResponse('CRED installation');
  }
  return { isInstalled: response.isInstalled };
}
