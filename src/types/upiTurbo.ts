import type { JsonObject } from './json';

export interface UpiTurboSuccess {
  success: true;
}

export interface UpiTurboDataResult {
  data: JsonObject;
}

export interface UpiTurboInitializeRequest {
  sessionToken: string;
  customerMobile?: string;
  customerId?: string;
  color?: string;
  feeBearer?: boolean;
}

export interface UpiTurboUpdateSessionRequest {
  sessionToken: string;
}

export type UpiTurboAccountsAction =
  | { action: 'getLinked'; customerId?: string; customerMobile?: string }
  | { action: 'getLinkedBank'; customerId?: string; customerMobile?: string }
  | { action: 'link'; account: JsonObject }
  | { action: 'linkWithUi'; account?: JsonObject; bankAccount?: JsonObject }
  | { action: 'manage'; account?: JsonObject; customerId?: string }
  | { action: 'prefetch'; customerId?: string; customerMobile?: string }
  | { action: 'prefetchWithUi'; customerId?: string; customerMobile?: string }
  | { action: 'delink'; account: JsonObject };

export interface UpiTurboBalanceRequest {
  account: JsonObject;
}

export type UpiTurboPinAction =
  | { action: 'setWithUi'; account: JsonObject; card?: JsonObject }
  | { action: 'reset'; account: JsonObject; card?: JsonObject }
  | { action: 'change'; account: JsonObject; card?: JsonObject };

type TpvFields = {
  bankAccount: JsonObject;
  orderId?: string;
  customerId?: string;
  customerMobile?: string;
  displayName?: string;
  color?: string;
};

export type UpiTurboTpvAction =
  | ({ action: 'configure' } & TpvFields)
  | ({ action: 'link' } & TpvFields)
  | ({ action: 'linkWithUi' } & TpvFields);

export type UpiTurboMandatesAction =
  | { action: 'create'; account?: JsonObject; requestBody: JsonObject }
  | { action: 'get'; mandateId?: string; umn?: string }
  | { action: 'list'; account?: JsonObject; customerId?: string }
  | {
      action: 'update';
      mandate?: JsonObject;
      requestBody?: JsonObject;
      umn?: string;
    }
  | {
      action: 'manage';
      autopayUi?: JsonObject;
      mandate?: JsonObject;
      umn?: string;
    };
