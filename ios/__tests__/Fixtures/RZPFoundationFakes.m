#import "RZPFoundationFakes.h"

#import "../../external/RZPExternalPaymentOperations.h"
#import "../../upiTurbo/RZPUPITurboOperations.h"
#import "../../wallets/RZPWalletOperations.h"

@implementation RZPRecordingSettlementTarget

- (void)resolve:(NSString *)value
{
  self.value = value;
  self.settlementCount += 1;
}

- (void)reject:(RZPNativeError *)error
{
  self.error = error;
  self.settlementCount += 1;
}

@end


@implementation RZPFakeRazorpaySDK

- (instancetype)init
{
  self = [super init];
  if (self != nil) {
    _paymentMethods = @{};
    _recommendations = @{};
    _VPAData = @{};
    _VPAFailureData = @{};
    _cardNetwork = @"";
    _credSuccessData = @{};
    _credFailureMessage = @"";
  }
  return self;
}

- (void)getPaymentMethodsWithOptions:(NSDictionary<NSString *, id> *)options
                              success:(void (^)(NSDictionary<NSString *, id> *))success
                              failure:(dispatch_block_t)failure
{
  self.lastPaymentMethodOptions = options;
  self.paymentMethodsSuccess = success;
  self.paymentMethodsFailure = failure;
  if (self.holdPaymentMethods) {
    return;
  }
  if (self.failPaymentMethods) {
    failure();
  } else {
    success(self.paymentMethods);
  }
}

- (void)getRecommendedInstrumentsWithOptions:(NSDictionary<NSString *, id> *)options
                                      success:(void (^)(NSDictionary<NSString *, id> *))success
                                      failure:(dispatch_block_t)failure
{
  self.lastRecommendationOptions = options;
  self.recommendationsSuccess = success;
  self.recommendationsFailure = failure;
  if (self.holdRecommendations) {
    return;
  }
  if (self.failRecommendations) {
    failure();
  } else {
    success(self.recommendations);
  }
}

- (void)getSubscriptionAmountWithSubscriptionID:(NSString *)subscriptionID
                                        success:(void (^)(uint64_t))success
                                        failure:(dispatch_block_t)failure
{
  self.lastSubscriptionID = subscriptionID;
  if (self.failSubscriptionAmount) {
    failure();
  } else {
    success(self.subscriptionAmount);
  }
}

- (void)getSubscriptionAmountWithOptions:(NSDictionary<NSString *, id> *)options
                                  success:(void (^)(uint64_t))success
                                  failure:(dispatch_block_t)failure
{
  self.lastSubscriptionOptions = options;
  if (self.failSubscriptionAmount) {
    failure();
  } else {
    success(self.subscriptionAmount);
  }
}

- (void)validateVPA:(NSString *)VPA
            success:(void (^)(NSDictionary<NSString *, id> *))success
            failure:(void (^)(NSDictionary<NSString *, id> *))failure
{
  self.lastVPA = VPA;
  if (self.failVPA) {
    failure(self.VPAFailureData);
  } else {
    success(self.VPAData);
  }
}

- (BOOL)isCardValid:(__unused NSString *)cardNumber
{
  return self.cardValid;
}

- (NSString *)cardNetworkForNumber:(__unused NSString *)cardNumber
{
  return self.cardNetwork;
}

- (NSInteger)cardNetworkLength:(__unused NSString *)network
{
  return self.cardNetworkLength;
}

- (NSURL *)bankLogoURLForCode:(NSString *)bankCode
{
  self.lastBankLogoCode = bankCode;
  return self.bankLogoURL;
}

- (NSURL *)walletLogoURLForName:(NSString *)walletName
{
  self.lastWalletLogoName = walletName;
  return self.walletLogoURL;
}

- (NSURL *)walletSquareLogoURLForName:(NSString *)walletName
{
  self.lastWalletSquareLogoName = walletName;
  return self.walletSquareLogoURL;
}

- (void)authorize:(NSDictionary<NSString *, id> *)options
{
  self.authorizeCount += 1;
  self.authorizedOptions = options;
  if (self.throwOnAuthorize) {
    @throw [NSException exceptionWithName:@"FakeAuthorizeFailure"
                                   reason:@"sensitive fixture"
                                 userInfo:nil];
  }
}

- (void)payWithCred:(NSDictionary<NSString *, id> *)options
             success:(void (^)(id _Nullable))success
             failure:(void (^)(id _Nullable))failure
{
  self.credPaymentCount += 1;
  self.credOptions = options;
  self.credSuccess = success;
  self.credFailure = failure;
  if (self.throwOnCredPayment) {
    @throw [NSException exceptionWithName:@"FakeCredFailure"
                                   reason:@"sensitive fixture"
                                 userInfo:nil];
  }
  if (self.holdCredPayment) {
    return;
  }
  if (self.failCredPayment) {
    failure(self.credFailureMessage);
  } else {
    success(self.credSuccessData);
  }
}

- (void)payWithExternalPaymentEntities:(NSArray<id> *)entities
                               options:(NSDictionary<NSString *, id> *)options
{
  self.externalPaymentEntities = entities;
  self.authorizedOptions = options;
}

- (void)getCardFlowsWithOptions:(NSDictionary<NSString *, id> *)options
                       callback:(void (^)(BOOL))callback
{
  self.cardFlowOptions = options;
  self.cardFlowCallback = callback;
  if (self.throwOnCardFlow) {
    @throw [NSException exceptionWithName:@"FakeCardFlowFailure"
                                   reason:@"sensitive fixture"
                                 userInfo:nil];
  }
}

- (void)getCardOTPDataWithResponse:(void (^)(BOOL))response
{
  self.cardOTPDataResponse = response;
  if (self.throwOnCardOTPData) {
    @throw [NSException exceptionWithName:@"FakeCardOTPDataFailure"
                                   reason:@"sensitive fixture"
                                 userInfo:nil];
  }
}

- (void)submitOTP:(NSString *)OTP
{
  self.submitOTPCount += 1;
  self.submittedOTP = OTP;
  if (self.throwOnSubmitOTP) {
    @throw [NSException exceptionWithName:@"FakeSubmitOTPFailure"
                                   reason:@"otp=123456"
                                 userInfo:nil];
  }
}

- (void)resendOTPWithResponse:(void (^)(BOOL))response
{
  self.resendOTPResponse = response;
  if (self.throwOnResendOTP) {
    @throw [NSException exceptionWithName:@"FakeResendOTPFailure"
                                   reason:@"sensitive fixture"
                                 userInfo:nil];
  }
}

- (void)redirectToBankPage
{
  self.redirectToBankPageCount += 1;
  if (self.throwOnRedirectToBankPage) {
    @throw [NSException exceptionWithName:@"FakeRedirectFailure"
                                   reason:@"sensitive fixture"
                                 userInfo:nil];
  }
}

- (void)userCancelledPayment
{
  self.userCancelledPaymentCount += 1;
}

- (void)setPaymentDelegate:(RZPRazorpayPaymentDelegate *)delegate
{
  self.paymentDelegate = delegate;
}

- (void)close
{
  self.closeCount += 1;
  self.paymentDelegate = nil;
  self.webView = nil;
  self.paymentMethodsSuccess = nil;
  self.paymentMethodsFailure = nil;
  self.recommendationsSuccess = nil;
  self.recommendationsFailure = nil;
  self.credSuccess = nil;
  self.credFailure = nil;
  self.cardFlowCallback = nil;
  self.cardOTPDataResponse = nil;
  self.resendOTPResponse = nil;
  if (self.throwOnClose) {
    @throw [NSException exceptionWithName:@"FakeCloseFailure" reason:@"sensitive fixture" userInfo:nil];
  }
}

@end


@implementation RZPFakePaymentCallbackTarget

- (void)paymentDidSucceedWithID:(id)paymentID data:(id)data
{
  self.paymentID = paymentID;
  self.successData = data;
}

- (void)paymentDidFailWithCode:(int32_t)code
                   description:(id)description
                          data:(id)data
{
  self.errorCode = code;
  self.errorDescription = description;
  self.errorData = data;
}

@end


@implementation RZPFakeRazorpaySDKFactory

- (instancetype)init
{
  self = [super init];
  if (self != nil) {
    _instances = [NSMutableArray new];
    _UPIApps = @[];
    _nonInteractivePaymentMethods = @{};
    _nonInteractiveRecommendations = @{};
    _nonInteractiveVPAData = @{};
    _nonInteractiveVPAFailureData = @{};
    _nonInteractiveCardNetwork = @"";
    _interactiveCredSuccessData = @{};
    _interactiveCredFailureMessage = @"";
  }
  return self;
}

- (void)getUPIAppsRecurring:(BOOL)recurring
                    handler:(void (^)(NSArray<NSDictionary<NSString *, id> *> *))handler
{
  self.lastUPIRecurring = recurring;
  self.UPIAppsHandler = handler;
  if (!self.holdUPIApps) {
    handler(self.UPIApps);
  }
}

- (id<RZPRazorpaySDK>)createNonInteractiveSDKWithKeyID:(NSString *)keyID
{
  RZPFakeRazorpaySDK *SDK = [RZPFakeRazorpaySDK new];
  SDK.keyID = keyID;
  SDK.paymentMethods = self.nonInteractivePaymentMethods;
  SDK.failPaymentMethods = self.nonInteractivePaymentMethodsFailure;
  SDK.holdPaymentMethods = self.holdNonInteractivePaymentMethods;
  SDK.recommendations = self.nonInteractiveRecommendations;
  SDK.failRecommendations = self.nonInteractiveRecommendationsFailure;
  SDK.holdRecommendations = self.holdNonInteractiveRecommendations;
  SDK.subscriptionAmount = self.nonInteractiveSubscriptionAmount;
  SDK.failSubscriptionAmount = self.nonInteractiveSubscriptionAmountFailure;
  SDK.VPAData = self.nonInteractiveVPAData;
  SDK.VPAFailureData = self.nonInteractiveVPAFailureData;
  SDK.failVPA = self.nonInteractiveVPAFailure;
  SDK.cardValid = self.nonInteractiveCardValid;
  SDK.cardNetwork = self.nonInteractiveCardNetwork;
  SDK.cardNetworkLength = self.nonInteractiveCardNetworkLength;
  SDK.bankLogoURL = self.nonInteractiveBankLogoURL;
  SDK.walletLogoURL = self.nonInteractiveWalletLogoURL;
  SDK.walletSquareLogoURL = self.nonInteractiveWalletSquareLogoURL;
  [self.instances addObject:SDK];
  return SDK;
}

- (id<RZPRazorpaySDK>)createInteractiveSDKWithKeyID:(NSString *)keyID
                                           delegate:(RZPRazorpayPaymentDelegate *)delegate
                                            webView:(WKWebView *)webView
                                              error:(__unused NSError **)error
{
  RZPFakeRazorpaySDK *SDK = [RZPFakeRazorpaySDK new];
  SDK.keyID = keyID;
  SDK.interactive = YES;
  SDK.throwOnAuthorize = self.interactiveAuthorizeThrows;
  SDK.throwOnCredPayment = self.interactiveCredThrows;
  SDK.credSuccessData = self.interactiveCredSuccessData;
  SDK.credFailureMessage = self.interactiveCredFailureMessage;
  SDK.failCredPayment = self.interactiveCredFailure;
  SDK.holdCredPayment = self.interactiveCredHold;
  SDK.amazonPayPlugin = self.interactiveAmazonPayPlugin;
  SDK.throwOnCardFlow = self.interactiveCardFlowThrows;
  SDK.throwOnCardOTPData = self.interactiveCardOTPDataThrows;
  SDK.throwOnSubmitOTP = self.interactiveSubmitOTPThrows;
  SDK.throwOnResendOTP = self.interactiveResendOTPThrows;
  SDK.throwOnRedirectToBankPage = self.interactiveRedirectToBankPageThrows;
  SDK.paymentDelegate = delegate;
  SDK.webView = webView;
  [self.instances addObject:SDK];
  return SDK;
}

- (id<RZPRazorpaySDK>)createInteractiveSDKWithKeyID:(NSString *)keyID
                                           delegate:(RZPRazorpayPaymentDelegate *)delegate
                                            webView:(WKWebView *)webView
                                    amazonPayPlugin:(id)amazonPayPlugin
                                              error:(__unused NSError **)error
{
  self.interactiveAmazonPayPlugin = amazonPayPlugin;
  return [self createInteractiveSDKWithKeyID:keyID delegate:delegate webView:webView error:error];
}

@end


@implementation RZPFakeExternalPaymentEntity

- (instancetype)init
{
  self = [super init];
  if (self != nil) {
    _plugin = [NSObject new];
  }
  return self;
}

- (id)razorpayPluginPaymentDelegate
{
  return self.plugin;
}

- (void)destroy
{
  self.destroyCount += 1;
}

@end


@implementation RZPFakeAmazonPayAdapter

- (instancetype)init
{
  self = [super init];
  if (self != nil) {
    _plugin = [NSObject new];
  }
  return self;
}

- (id)razorpayAmazonPayPlugin
{
  return self.plugin;
}

- (void)destroy
{
  self.destroyCount += 1;
}

@end


@implementation RZPFakeUPITurboAdapter

- (instancetype)init
{
  self = [super init];
  if (self != nil) {
    _paymentPlugin = [NSObject new];
  }
  return self;
}

- (void)initializeWithToken:(NSString *)token
                    payload:(NSDictionary<NSString *, id> *)payload
                 completion:(RZPPluginCompletion)completion
{
  [self throwIfRequested];
  self.lastPayload = payload;
  self.lastToken = token;
  [self complete:@{ @"success" : @YES } completion:completion];
}

- (void)updateSessionWithToken:(NSString *)token
                       payload:(NSDictionary<NSString *, id> *)payload
                    completion:(RZPPluginCompletion)completion
{
  [self throwIfRequested];
  self.lastPayload = payload;
  self.lastToken = token;
  [self complete:@{ @"success" : @YES } completion:completion];
}

- (void)accountsWithAction:(NSString *)action
                   payload:(NSDictionary<NSString *, id> *)payload
                completion:(RZPPluginCompletion)completion
{
  [self throwIfRequested];
  [self completeAction:action payload:payload completion:completion];
}

- (void)balanceWithAction:(NSString *)action
                  payload:(NSDictionary<NSString *, id> *)payload
               completion:(RZPPluginCompletion)completion
{
  [self throwIfRequested];
  [self completeAction:action payload:payload completion:completion];
}

- (void)pinWithAction:(NSString *)action
              payload:(NSDictionary<NSString *, id> *)payload
           completion:(RZPPluginCompletion)completion
{
  [self throwIfRequested];
  [self completeAction:action payload:payload completion:completion];
}

- (void)tpvWithAction:(NSString *)action
              payload:(NSDictionary<NSString *, id> *)payload
           completion:(RZPPluginCompletion)completion
{
  [self throwIfRequested];
  [self completeAction:action payload:payload completion:completion];
}

- (void)mandatesWithAction:(NSString *)action
                   payload:(NSDictionary<NSString *, id> *)payload
                completion:(RZPPluginCompletion)completion
{
  [self throwIfRequested];
  [self completeAction:action payload:payload completion:completion];
}

- (id)razorpayPaymentPlugin
{
  return self.paymentPlugin;
}

- (void)clearWithCompletion:(RZPPluginCompletion)completion
{
  [self throwIfRequested];
  self.clearCount += 1;
  [self complete:@{ @"success" : @YES } completion:completion];
}

- (void)destroy
{
  self.destroyCount += 1;
}

- (void)destroySessionWithCompletion:(RZPPluginCompletion)completion
{
  [self throwIfRequested];
  self.destroySessionCount += 1;
  [self complete:@{ @"success" : @YES } completion:completion];
}

- (void)throwIfRequested
{
  if (!self.throwNextCall) {
    return;
  }
  self.throwNextCall = NO;
  @throw [NSException exceptionWithName:@"FakeUPITurboFailure"
                                 reason:@"session token must not escape"
                               userInfo:nil];
}

- (void)completeAction:(NSString *)action
               payload:(NSDictionary<NSString *, id> *)payload
            completion:(RZPPluginCompletion)completion
{
  self.actionCount += 1;
  self.lastAction = action;
  self.lastPayload = payload;
  [self complete:@{ @"data" : @{ @"action" : action, @"payload" : payload ?: @{} } }
      completion:completion];
}

- (void)complete:(NSDictionary<NSString *, id> *)data completion:(RZPPluginCompletion)completion
{
  if (self.holdNextCompletion) {
    self.holdNextCompletion = NO;
    self.pendingCompletion = completion;
    return;
  }
  completion(data, nil);
}

@end


@implementation RZPWalletTestContext
@end

RZPWalletTestContext *RZPCreateWalletTestContext(RZPNativePluginRegistry *registry)
{
  UIViewController *presenter = [UIViewController new];
  (void)presenter.view;
  RZPWalletTestContext *context = [RZPWalletTestContext new];
  context.registry = registry;
  context.factory = [RZPFakeRazorpaySDKFactory new];
  context.owner = [[RZPRazorpaySDKOwner alloc]
      initWithPresenterProvider:^UIViewController *_Nullable {
        return presenter;
      }
      factory:context.factory];
  __weak RZPRazorpaySDKOwner *weakOwner = context.owner;
  context.coordinator = [[RZPInteractiveOperationCoordinator alloc]
      initWithTerminalCleanup:^{
        [weakOwner releaseInteractiveSDK];
      }];
  NSMutableDictionary<NSString *, RZPOperationHandler> *handlers = [NSMutableDictionary new];
  context.walletOperations = [[RZPWalletOperations alloc]
      initWithSDKOwner:context.owner
      interactiveOperations:context.coordinator
               registry:registry];
  [handlers addEntriesFromDictionary:context.walletOperations.handlers];
  context.externalPaymentOperations = [[RZPExternalPaymentOperations alloc]
      initWithSDKOwner:context.owner
      interactiveOperations:context.coordinator
               registry:registry];
  [handlers addEntriesFromDictionary:context.externalPaymentOperations.handlers];
  context.upiTurboOperations = [[RZPUPITurboOperations alloc]
      initWithSDKOwner:context.owner
      interactiveOperations:context.coordinator
               registry:registry
      timeoutScheduler:^dispatch_block_t(NSTimeInterval delay, dispatch_block_t action) {
        dispatch_block_t timeoutBlock = dispatch_block_create(0, action);
        dispatch_after(dispatch_time(DISPATCH_TIME_NOW, (int64_t)(delay * NSEC_PER_SEC)),
                       dispatch_get_main_queue(),
                       timeoutBlock);
        return ^{
          dispatch_block_cancel(timeoutBlock);
        };
      }
               timeout:10];
  [handlers addEntriesFromDictionary:context.upiTurboOperations.handlers];
  context.dispatcher = [[RZPOperationDispatcher alloc] initWithHandlers:handlers];
  return context;
}

RZPWalletTestContext *RZPCreateWalletTestContextWithTimeout(
    RZPFakeUPITurboAdapter *adapter,
    dispatch_block_t _Nullable *_Nullable timeoutAction)
{
  RZPNativePluginRegistry *registry = [RZPNativePluginRegistry new];
  [registry registerUPITurboAdapter:adapter];
  RZPWalletTestContext *context = RZPCreateWalletTestContext(registry);
  NSMutableDictionary<NSString *, RZPOperationHandler> *handlers = [NSMutableDictionary new];
  context.upiTurboOperations = [[RZPUPITurboOperations alloc]
      initWithSDKOwner:context.owner
      interactiveOperations:context.coordinator
               registry:registry
      timeoutScheduler:^dispatch_block_t(__unused NSTimeInterval delay, dispatch_block_t action) {
        if (timeoutAction != nil) {
          *timeoutAction = [action copy];
        }
        return ^{
          if (timeoutAction != nil) {
            *timeoutAction = nil;
          }
        };
      }
               timeout:10];
  [handlers addEntriesFromDictionary:context.upiTurboOperations.handlers];
  context.dispatcher = [[RZPOperationDispatcher alloc] initWithHandlers:handlers];
  return context;
}
