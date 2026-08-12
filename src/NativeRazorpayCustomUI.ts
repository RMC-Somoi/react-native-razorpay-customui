import { TurboModuleRegistry, type TurboModule } from 'react-native';

/**
 * Deliberately small Codegen transport seam.
 *
 * Razorpay exposes evolving dictionaries and many capability-specific
 * callbacks. The public TypeScript API owns validation and normalization;
 * native adapters dispatch versioned operation names and return JSON.
 */
export interface Spec extends TurboModule {
  invoke(operation: string, payloadJson: string): Promise<string>;
}

export default TurboModuleRegistry.getEnforcing<Spec>('RazorpayCustomUI');
