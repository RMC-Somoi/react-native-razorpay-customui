#import "RZPUPITurboOperations.h"
#import "RZPUPITurboPendingOperation.h"

#import <WebKit/WebKit.h>

#import "../dispatch/RZPRequestReader.h"
#import "../payments/RZPNativeDataFilter.h"
#import "../payments/RZPPaymentEnvelope.h"
#import "../sdk/RZPRazorpayPaymentDelegate.h"

static NSString *const RZPTurboInitializeOperation = @"upiTurbo.initialize.v1";
static NSString *const RZPTurboUpdateSessionOperation = @"upiTurbo.updateSession.v1";
static NSString *const RZPTurboAccountsOperation = @"upiTurbo.accounts.v1";
static NSString *const RZPTurboBalanceOperation = @"upiTurbo.balance.v1";
static NSString *const RZPTurboPINOperation = @"upiTurbo.pin.v1";
static NSString *const RZPTurboTPVOperation = @"upiTurbo.tpv.v1";
static NSString *const RZPTurboMandatesOperation = @"upiTurbo.mandates.v1";
static NSString *const RZPTurboPaymentSubmitOperation = @"upiTurbo.payments.submit.v1";
static NSString *const RZPTurboClearOperation = @"upiTurbo.clear.v1";
static NSString *const RZPTurboDestroyOperation = @"upiTurbo.destroy.v1";

static NSDictionary<NSString *, id> *RZPTurboActionFields(NSDictionary<NSString *, id> *payload,
                                                          NSSet<NSString *> *reservedFields)
{
  NSMutableDictionary<NSString *, id> *fields = [NSMutableDictionary new];
  [payload enumerateKeysAndObjectsUsingBlock:^(NSString *key, id value, BOOL *stop) {
    (void)stop;
    if (![reservedFields containsObject:key]) {
      fields[key] = value;
    }
  }];
  return fields;
}

static BOOL RZPTurboIsAllowedAction(NSString *kind, NSString *action)
{
  NSDictionary<NSString *, NSSet<NSString *> *> *actions = @{
    @"accounts" : [NSSet setWithArray:@[
      @"getLinked", @"getLinkedBank", @"link", @"linkWithUi", @"manage",
      @"prefetch", @"prefetchWithUi", @"delink",
    ]],
    @"pin" : [NSSet setWithArray:@[ @"setWithUi", @"reset", @"change" ]],
    @"tpv" : [NSSet setWithArray:@[ @"configure", @"link", @"linkWithUi" ]],
    @"mandates" : [NSSet setWithArray:@[ @"create", @"get", @"list", @"update", @"manage" ]],
  };
  return [actions[kind] containsObject:action];
}

static BOOL RZPTurboHasRequiredFields(NSDictionary<NSString *, id> *payload,
                                      NSString *kind,
                                      NSString *action)
{
  if ([kind isEqualToString:@"accounts"]) {
    return (![action isEqualToString:@"link"] && ![action isEqualToString:@"delink"]) ||
        RZPRequestRequiredDictionary(payload, @"account") != nil;
  }
  if ([kind isEqualToString:@"balance"] || [kind isEqualToString:@"pin"]) {
    return RZPRequestRequiredDictionary(payload, @"account") != nil;
  }
  if ([kind isEqualToString:@"tpv"]) {
    return RZPRequestRequiredDictionary(payload, @"bankAccount") != nil;
  }
  if ([kind isEqualToString:@"mandates"] && [action isEqualToString:@"create"]) {
    return RZPRequestRequiredDictionary(payload, @"requestBody") != nil;
  }
  return YES;
}

static BOOL RZPTurboHasValidKnownObjectFields(NSDictionary<NSString *, id> *payload)
{
  for (NSString *field in @[
         @"account",
         @"autopayUi",
         @"bankAccount",
         @"card",
         @"mandate",
         @"requestBody",
       ]) {
    if (!RZPRequestReadOptionalDictionary(payload, field, NULL)) {
      return NO;
    }
  }
  return YES;
}

static NSDictionary<NSString *, id> *RZPTurboSemanticEnvelope(id data)
{
  @try {
    id semanticData = [data isKindOfClass:[NSDictionary class]] &&
            [((NSDictionary *)data)[@"data"] isKindOfClass:[NSDictionary class]]
        ? ((NSDictionary *)data)[@"data"]
        : data;
    return @{ @"data" : RZPFilterPublicNativeData(semanticData) };
  } @catch (__unused NSException *exception) {
    return @{ @"data" : @{} };
  }
}

static RZPNativeError *RZPTurboInvalidPayload(void)
{
  return [RZPNativeError errorWithCode:@"E_INVALID_ARGUMENT"
                               message:@"The operation payload is invalid."];
}

static RZPNativeError *RZPTurboUnavailable(void)
{
  return [RZPNativeError errorWithCode:@"E_UNAVAILABLE"
                               message:@"The requested UPI Turbo adapter is not registered."];
}

static RZPNativeError *RZPTurboInvalidState(void)
{
  return [RZPNativeError errorWithCode:@"E_INVALID_STATE"
                               message:@"UPI Turbo must be initialized before this operation."];
}

static RZPNativeError *RZPTurboBusy(void)
{
  return [RZPNativeError errorWithCode:@"E_BUSY"
                               message:@"Another UPI Turbo operation is already pending."];
}

static RZPNativeError *RZPTurboSDKFailure(void)
{
  return [RZPNativeError errorWithCode:@"E_SDK"
                               message:@"The UPI Turbo operation failed."];
}

static NSString *_Nullable RZPTurboSerialize(id envelope)
{
  if (![NSJSONSerialization isValidJSONObject:envelope]) {
    return nil;
  }
  NSError *error = nil;
  NSData *data = [NSJSONSerialization dataWithJSONObject:envelope options:0 error:&error];
  if (data == nil || error != nil) {
    return nil;
  }
  return [[NSString alloc] initWithData:data encoding:NSUTF8StringEncoding];
}

static void RZPTurboOnMain(dispatch_block_t block)
{
  if (NSThread.isMainThread) {
    block();
  } else {
    dispatch_async(dispatch_get_main_queue(), block);
  }
}

@interface RZPTurboPaymentTarget : NSObject <RZPRazorpayPaymentCallbackTarget>
- (instancetype)initWithSettlement:(RZPSettlement *)settlement;
@end

@implementation RZPTurboPaymentTarget {
  RZPSettlement *_settlement;
}

- (instancetype)initWithSettlement:(RZPSettlement *)settlement
{
  self = [super init];
  if (self != nil) {
    _settlement = settlement;
  }
  return self;
}

- (void)paymentDidSucceedWithID:(id)paymentID data:(id)data
{
  RZPTurboOnMain(^{
    NSString *json = RZPPaymentSerializeSuccessEnvelope(paymentID, data);
    if (json == nil) {
      [self->_settlement reject:RZPTurboSDKFailure()];
    } else {
      [self->_settlement resolve:json];
    }
  });
}

- (void)paymentDidFailWithCode:(int32_t)code
                   description:(id)description
                          data:(__unused id)data
{
  RZPTurboOnMain(^{
    [self->_settlement reject:RZPPaymentCallbackIndicatesCancellation(code, description)
                                  ? [RZPNativeError errorWithCode:@"E_CANCELLED"
                                                           message:@"The payment was cancelled."]
                                  : [RZPNativeError errorWithCode:@"E_PAYMENT_FAILED"
                                                           message:@"Razorpay UPI Turbo payment failed."]];
  });
}

@end

@interface RZPUPITurboOperations ()
@property (nonatomic, strong) RZPRazorpaySDKOwner *SDKOwner;
@property (nonatomic, strong) RZPInteractiveOperationCoordinator *interactiveOperations;
@property (nonatomic, strong, nullable) RZPNativePluginRegistry *registry;
@property (nonatomic, copy) RZPOperationTimeoutScheduler timeoutScheduler;
@property (nonatomic, assign) NSTimeInterval timeout;
@property (nonatomic, weak, nullable) id<RZPUPITurboAdapter> initializedAdapter;
@property (nonatomic, strong, nullable) RZPUPITurboPendingOperation *pendingOperation;
@end

@implementation RZPUPITurboOperations

- (instancetype)initWithSDKOwner:(RZPRazorpaySDKOwner *)SDKOwner
           interactiveOperations:(RZPInteractiveOperationCoordinator *)interactiveOperations
                         registry:(RZPNativePluginRegistry *)registry
                timeoutScheduler:(RZPOperationTimeoutScheduler)timeoutScheduler
                          timeout:(NSTimeInterval)timeout
{
  self = [super init];
  if (self != nil) {
    _SDKOwner = SDKOwner;
    _interactiveOperations = interactiveOperations;
    _registry = registry;
    _timeoutScheduler = [timeoutScheduler copy];
    _timeout = timeout;
  }
  return self;
}

- (NSDictionary<NSString *, RZPOperationHandler> *)handlers
{
  RZPUPITurboOperations *operations = self;
  return @{
    RZPTurboInitializeOperation : ^(NSDictionary<NSString *, id> *payload,
                                    RZPSettlement *settlement) {
      [operations initialize:payload settlement:settlement];
    },
    RZPTurboUpdateSessionOperation : ^(NSDictionary<NSString *, id> *payload,
                                       RZPSettlement *settlement) {
      [operations updateSession:payload settlement:settlement];
    },
    RZPTurboAccountsOperation : ^(NSDictionary<NSString *, id> *payload,
                                  RZPSettlement *settlement) {
      [operations semantic:payload settlement:settlement kind:@"accounts"];
    },
    RZPTurboBalanceOperation : ^(NSDictionary<NSString *, id> *payload,
                                 RZPSettlement *settlement) {
      [operations semantic:payload settlement:settlement kind:@"balance"];
    },
    RZPTurboPINOperation : ^(NSDictionary<NSString *, id> *payload,
                             RZPSettlement *settlement) {
      [operations semantic:payload settlement:settlement kind:@"pin"];
    },
    RZPTurboTPVOperation : ^(NSDictionary<NSString *, id> *payload,
                             RZPSettlement *settlement) {
      [operations semantic:payload settlement:settlement kind:@"tpv"];
    },
    RZPTurboMandatesOperation : ^(NSDictionary<NSString *, id> *payload,
                                  RZPSettlement *settlement) {
      [operations semantic:payload settlement:settlement kind:@"mandates"];
    },
    RZPTurboPaymentSubmitOperation : ^(NSDictionary<NSString *, id> *payload,
                                       RZPSettlement *settlement) {
      [operations submitPayment:payload settlement:settlement];
    },
    RZPTurboClearOperation : ^(NSDictionary<NSString *, id> *payload,
                               RZPSettlement *settlement) {
      [operations clear:payload settlement:settlement];
    },
    RZPTurboDestroyOperation : ^(NSDictionary<NSString *, id> *payload,
                                 RZPSettlement *settlement) {
      [operations destroy:payload settlement:settlement];
    },
  };
}

- (void)initialize:(NSDictionary<NSString *, id> *)payload settlement:(RZPSettlement *)settlement
{
  NSString *keyID = RZPRequestRequiredNonBlankString(payload, @"keyId");
  NSString *sessionToken = RZPRequestRequiredNonBlankString(payload, @"sessionToken");
  if (keyID == nil || sessionToken == nil) {
    [settlement reject:RZPTurboInvalidPayload()];
    return;
  }
  if (![self rejectBusyIfPending:settlement]) {
    return;
  }
  id<RZPUPITurboAdapter> adapter = [self adapterForSettlement:settlement];
  if (adapter == nil) {
    return;
  }
  RZPUPITurboPendingOperation *operation =
      [self claimPending:settlement adapter:adapter initializedAfterSuccess:@YES];
  NSDictionary *fields = RZPTurboActionFields(
      payload, [NSSet setWithArray:@[ @"keyId", @"sessionToken" ]]);
  @try {
    [adapter initializeWithToken:sessionToken payload:fields completion:
        ^(id data, id error) {
          (void)data;
          RZPTurboOnMain(^{
            [self finishPendingOperation:operation
                                    data:@{ @"success" : @YES }
                                   error:error];
          });
        }];
  } @catch (__unused NSException *exception) {
    [self finishPendingOperation:operation data:nil error:[NSError errorWithDomain:@"RazorpayCustomUI"
                                                                                 code:1
                                                                             userInfo:nil]];
  }
}

- (void)updateSession:(NSDictionary<NSString *, id> *)payload settlement:(RZPSettlement *)settlement
{
  NSString *keyID = RZPRequestRequiredNonBlankString(payload, @"keyId");
  NSString *sessionToken = RZPRequestRequiredNonBlankString(payload, @"sessionToken");
  if (keyID == nil || sessionToken == nil) {
    [settlement reject:RZPTurboInvalidPayload()];
    return;
  }
  if (![self rejectBusyIfPending:settlement]) {
    return;
  }
  id<RZPUPITurboAdapter> adapter = [self initializedAdapterForSettlement:settlement];
  if (adapter == nil) {
    return;
  }
  RZPUPITurboPendingOperation *operation =
      [self claimPending:settlement adapter:adapter initializedAfterSuccess:nil];
  NSDictionary *fields = RZPTurboActionFields(
      payload, [NSSet setWithArray:@[ @"keyId", @"sessionToken" ]]);
  @try {
    [adapter updateSessionWithToken:sessionToken payload:fields completion:
        ^(id data, id error) {
          (void)data;
          RZPTurboOnMain(^{
            [self finishPendingOperation:operation
                                    data:@{ @"success" : @YES }
                                   error:error];
          });
        }];
  } @catch (__unused NSException *exception) {
    [self finishPendingOperation:operation data:nil error:[NSError errorWithDomain:@"RazorpayCustomUI"
                                                                                 code:1
                                                                             userInfo:nil]];
  }
}

- (void)semantic:(NSDictionary<NSString *, id> *)payload
      settlement:(RZPSettlement *)settlement
            kind:(NSString *)kind
{
  NSString *keyID = RZPRequestRequiredNonBlankString(payload, @"keyId");
  NSString *action = [kind isEqualToString:@"balance"]
      ? @"get"
      : RZPRequestRequiredNonBlankString(payload, @"action");
  if (keyID == nil) {
    [settlement reject:RZPTurboInvalidPayload()];
    return;
  }
  if ([kind isEqualToString:@"balance"] && payload[@"action"] != nil) {
    [settlement reject:RZPTurboInvalidPayload()];
    return;
  }
  if ((![kind isEqualToString:@"balance"] &&
       (action == nil || !RZPTurboIsAllowedAction(kind, action))) ||
      !RZPTurboHasRequiredFields(payload, kind, action) ||
      !RZPTurboHasValidKnownObjectFields(payload)) {
    [settlement reject:RZPTurboInvalidPayload()];
    return;
  }
  if (![self rejectBusyIfPending:settlement]) {
    return;
  }
  id<RZPUPITurboAdapter> adapter = [self initializedAdapterForSettlement:settlement];
  if (adapter == nil) {
    return;
  }
  RZPUPITurboPendingOperation *operation =
      [self claimPending:settlement adapter:adapter initializedAfterSuccess:nil];
  RZPPluginCompletion completion = ^(id data, id error) {
    RZPTurboOnMain(^{
      [self finishPendingOperation:operation
                              data:RZPTurboSemanticEnvelope(data)
                             error:error];
    });
  };
  NSDictionary<NSString *, id> *data = RZPTurboActionFields(
      payload, [NSSet setWithArray:@[ @"action", @"keyId" ]]);
  @try {
    if ([kind isEqualToString:@"accounts"]) {
      [adapter accountsWithAction:action payload:data completion:completion];
    } else if ([kind isEqualToString:@"balance"]) {
      [adapter balanceWithAction:action payload:data completion:completion];
    } else if ([kind isEqualToString:@"pin"]) {
      [adapter pinWithAction:action payload:data completion:completion];
    } else if ([kind isEqualToString:@"tpv"]) {
      [adapter tpvWithAction:action payload:data completion:completion];
    } else {
      [adapter mandatesWithAction:action payload:data completion:completion];
    }
  } @catch (__unused NSException *exception) {
    [self finishPendingOperation:operation data:nil error:[NSError errorWithDomain:@"RazorpayCustomUI"
                                                                                 code:1
                                                                             userInfo:nil]];
  }
}

- (void)submitPayment:(NSDictionary<NSString *, id> *)payload settlement:(RZPSettlement *)settlement
{
  NSString *keyID = RZPRequestRequiredNonBlankString(payload, @"keyId");
  NSDictionary<NSString *, id> *options = RZPRequestRequiredDictionary(payload, @"options");
  if (keyID == nil || options == nil) {
    [settlement reject:RZPTurboInvalidPayload()];
    return;
  }
  if (![self rejectBusyIfPending:settlement]) {
    return;
  }
  id<RZPUPITurboAdapter> adapter = [self initializedAdapterForSettlement:settlement];
  if (adapter == nil) {
    return;
  }
  id paymentPlugin = nil;
  @try {
    paymentPlugin = [adapter razorpayPaymentPlugin];
  } @catch (__unused NSException *exception) {
    [settlement reject:RZPTurboSDKFailure()];
    return;
  }
  if (paymentPlugin == nil) {
    [settlement reject:RZPTurboUnavailable()];
    return;
  }
  if (![self.interactiveOperations claimSettlement:settlement]) {
    return;
  }
  RZPRazorpayPaymentDelegate *delegate =
      [[RZPRazorpayPaymentDelegate alloc] initWithTarget:
          [[RZPTurboPaymentTarget alloc] initWithSettlement:settlement]];
  WKWebView *webView = [WKWebView new];
  RZPNativeError *acquisitionError = nil;
  id<RZPRazorpaySDK> SDK = [self.SDKOwner acquireInteractiveSDKWithKeyID:keyID
                                                                delegate:delegate
                                                                 webView:webView
                                                                   error:&acquisitionError];
  if (SDK == nil) {
    [settlement reject:acquisitionError ?: RZPTurboSDKFailure()];
    return;
  }
  @try {
    [SDK payWithExternalPaymentEntities:@[ paymentPlugin ] options:options];
  } @catch (__unused NSException *exception) {
    [settlement reject:RZPTurboSDKFailure()];
  }
}

- (void)clear:(NSDictionary<NSString *, id> *)payload settlement:(RZPSettlement *)settlement
{
  NSString *keyID = RZPRequestRequiredNonBlankString(payload, @"keyId");
  if (keyID == nil ||
      !RZPRequestHasExactFields(payload, [NSSet setWithObject:@"keyId"])) {
    [settlement reject:RZPTurboInvalidPayload()];
    return;
  }
  if (![self rejectBusyIfPending:settlement]) {
    return;
  }
  id<RZPUPITurboAdapter> adapter = [self adapterForSettlement:settlement];
  if (adapter == nil) {
    return;
  }
  RZPUPITurboPendingOperation *operation =
      [self claimPending:settlement adapter:adapter initializedAfterSuccess:@NO];
  @try {
    [adapter clearWithCompletion:^(id data, id error) {
      (void)data;
      RZPTurboOnMain(^{
        [self finishPendingOperation:operation
                                data:@{ @"success" : @YES }
                               error:error];
      });
    }];
  } @catch (__unused NSException *exception) {
    [self finishPendingOperation:operation data:nil error:[NSError errorWithDomain:@"RazorpayCustomUI"
                                                                                 code:1
                                                                             userInfo:nil]];
  }
}

- (void)destroy:(NSDictionary<NSString *, id> *)payload settlement:(RZPSettlement *)settlement
{
  NSString *keyID = RZPRequestRequiredNonBlankString(payload, @"keyId");
  if (keyID == nil ||
      !RZPRequestHasExactFields(payload, [NSSet setWithObject:@"keyId"])) {
    [settlement reject:RZPTurboInvalidPayload()];
    return;
  }
  if (![self rejectBusyIfPending:settlement]) {
    return;
  }
  id<RZPUPITurboAdapter> adapter = [self adapterForSettlement:settlement];
  if (adapter == nil) {
    return;
  }
  if (![adapter respondsToSelector:@selector(destroySessionWithCompletion:)]) {
    [settlement reject:RZPTurboUnavailable()];
    return;
  }
  RZPUPITurboPendingOperation *operation =
      [self claimPending:settlement adapter:adapter initializedAfterSuccess:@NO];
  @try {
    [adapter destroySessionWithCompletion:^(id data, id error) {
      (void)data;
      RZPTurboOnMain(^{
        [self finishPendingOperation:operation
                                data:@{ @"success" : @YES }
                               error:error];
      });
    }];
  } @catch (__unused NSException *exception) {
    [self finishPendingOperation:operation data:nil error:[NSError errorWithDomain:@"RazorpayCustomUI"
                                                                                 code:1
                                                                             userInfo:nil]];
  }
}

- (id<RZPUPITurboAdapter>)adapterForSettlement:(RZPSettlement *)settlement
{
  id<RZPUPITurboAdapter> adapter = [self.registry upiTurboAdapter];
  if (adapter == nil) {
    [settlement reject:RZPTurboUnavailable()];
    return nil;
  }
  return adapter;
}

- (id<RZPUPITurboAdapter>)initializedAdapterForSettlement:(RZPSettlement *)settlement
{
  id<RZPUPITurboAdapter> adapter = [self adapterForSettlement:settlement];
  if (adapter == nil) {
    return nil;
  }
  if (self.initializedAdapter != adapter) {
    [settlement reject:RZPTurboInvalidState()];
    return nil;
  }
  return adapter;
}

- (RZPUPITurboPendingOperation *)claimPending:(RZPSettlement *)settlement
                                      adapter:(id<RZPUPITurboAdapter>)adapter
                      initializedAfterSuccess:(NSNumber *)initializedAfterSuccess
{
  if (![self rejectBusyIfPending:settlement]) {
    return nil;
  }
  RZPUPITurboPendingOperation *operation = [[RZPUPITurboPendingOperation alloc]
      initWithSettlement:settlement
      adapter:adapter
      initializedAfterSuccess:initializedAfterSuccess];
  self.pendingOperation = operation;
  __weak RZPUPITurboOperations *weakSelf = self;
  __weak RZPUPITurboPendingOperation *weakOperation = operation;
  dispatch_block_t cancelTimeout = self.timeoutScheduler(self.timeout, ^{
    RZPTurboOnMain(^{
      [weakSelf finishPendingOperation:weakOperation
                                  data:nil
                                 error:[NSError errorWithDomain:@"RazorpayCustomUI"
                                                           code:1
                                                       userInfo:nil]];
    });
  });
  if (self.pendingOperation == operation) {
    [operation installTimeoutCancellation:cancelTimeout];
  } else if (cancelTimeout != nil) {
    cancelTimeout();
  }
  return operation;
}

- (BOOL)rejectBusyIfPending:(RZPSettlement *)settlement
{
  if (self.pendingOperation != nil) {
    [settlement reject:RZPTurboBusy()];
    return NO;
  }
  return YES;
}

- (void)finishPendingOperation:(RZPUPITurboPendingOperation *)operation
                          data:(id)data
                         error:(id)error
{
  if (operation == nil || self.pendingOperation != operation) {
    return;
  }
  self.pendingOperation = nil;
  [operation cancelTimeout];
  RZPSettlement *settlement = operation.settlement;
  if ([self.registry upiTurboAdapter] != operation.adapter) {
    [settlement reject:RZPTurboUnavailable()];
    return;
  }
  if (error != nil) {
    [settlement reject:RZPTurboSDKFailure()];
    return;
  }
  NSString *json = RZPTurboSerialize(data ?: @{ @"success" : @YES });
  if (json == nil) {
    [settlement reject:RZPTurboSDKFailure()];
  } else {
    if (operation.initializedAfterSuccess != nil) {
      if (operation.initializedAfterSuccess.boolValue) {
        self.initializedAdapter = operation.adapter;
      } else if (self.initializedAdapter == operation.adapter) {
        self.initializedAdapter = nil;
      }
    }
    [settlement resolve:json];
  }
}

- (void)invalidate
{
  RZPUPITurboPendingOperation *operation = self.pendingOperation;
  self.pendingOperation = nil;
  [operation cancelTimeout];
  [operation.settlement reject:[RZPNativeError errorWithCode:@"E_UNAVAILABLE"
                                                     message:@"The React Native bridge is no longer available."]];
  self.initializedAdapter = nil;
  self.registry = nil;
}

@end
