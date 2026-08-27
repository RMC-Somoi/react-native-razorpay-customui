#import "RazorpayCustomUI.h"

#import <React/RCTUtils.h>

#import "assets/RZPAssetOperations.h"
#import "dispatch/RZPOperationDispatcher.h"
#import "discovery/RZPDiscoveryOperations.h"
#import "external/RZPExternalPaymentOperations.h"
#import "lifecycle/RZPInteractiveOperationCoordinator.h"
#import "lifecycle/RZPRazorpaySDKOwner.h"
#import "payments/cards/RZPCardOTPOperations.h"
#import "payments/RZPPaymentOperations.h"
#import "plugins/RZPNativePluginRegistry.h"
#import "recommendations/RZPRecommendationOperations.h"
#import "subscriptions/RZPSubscriptionOperations.h"
#import "upi/RZPUPIOperations.h"
#import "upiTurbo/RZPUPITurboOperations.h"
#import "wallets/RZPWalletOperations.h"

static NSString *const RZPiOSSDKVersion = @"2.2.1";
static NSString *const RZPSDKVersionsOperation = @"sdk.getVersions.v1";

static void RZPExecuteOnMainQueue(dispatch_block_t block)
{
  if (NSThread.isMainThread) {
    block();
  } else {
    dispatch_async(dispatch_get_main_queue(), block);
  }
}

static void RZPExecuteSynchronouslyOnMainQueue(dispatch_block_t block)
{
  if (NSThread.isMainThread) {
    block();
  } else {
    dispatch_sync(dispatch_get_main_queue(), block);
  }
}

@interface RZPPromiseSettlementTarget : NSObject <RZPSettlementTarget>

- (instancetype)initWithResolve:(RCTPromiseResolveBlock)resolve
                          reject:(RCTPromiseRejectBlock)reject;

@end

@interface RazorpayCustomUI ()

@property (nonatomic, strong) RZPOperationDispatcher *dispatcher;
@property (nonatomic, strong) RZPRazorpaySDKOwner *SDKOwner;
@property (nonatomic, strong) RZPInteractiveOperationCoordinator *interactiveOperations;
@property (nonatomic, strong, nullable) RZPNativePluginRegistry *pluginRegistry;
@property (nonatomic, strong) RZPExternalPaymentOperations *externalPaymentOperations;
@property (nonatomic, strong) RZPUPITurboOperations *upiTurboOperations;
@property (nonatomic, strong) RZPWalletOperations *walletOperations;
@property (nonatomic, strong) NSNotificationCenter *notificationCenter;
@property (nonatomic, assign) BOOL invalidated;

- (instancetype)initWithPresenterProvider:(RZPPresenterProvider)presenterProvider
                                   factory:(id<RZPRazorpaySDKFactory>)factory
                        notificationCenter:(NSNotificationCenter *)notificationCenter;

@end


@implementation RazorpayCustomUI

+ (BOOL)requiresMainQueueSetup
{
  return YES;
}

- (dispatch_queue_t)methodQueue
{
  return dispatch_get_main_queue();
}

- (instancetype)init
{
  return [self initWithPresenterProvider:^UIViewController *_Nullable {
    return RCTPresentedViewController();
  }
                              factory:[RZPProductionRazorpaySDKFactory new]
                   notificationCenter:NSNotificationCenter.defaultCenter];
}

- (instancetype)initWithPresenterProvider:(RZPPresenterProvider)presenterProvider
                                   factory:(id<RZPRazorpaySDKFactory>)factory
                        notificationCenter:(NSNotificationCenter *)notificationCenter
{
  NSCAssert(NSThread.isMainThread,
            @"RazorpayCustomUI must be initialized on the main thread.");
  self = [super init];
  if (self != nil) {
    _SDKOwner = [[RZPRazorpaySDKOwner alloc]
        initWithPresenterProvider:presenterProvider
                         factory:factory];
    _pluginRegistry = RZPNativePluginRegistry.sharedRegistry;

    __weak RZPRazorpaySDKOwner *weakOwner = _SDKOwner;
    _interactiveOperations = [[RZPInteractiveOperationCoordinator alloc]
        initWithTerminalCleanup:^{
          RZPExecuteSynchronouslyOnMainQueue(^{
            [weakOwner releaseInteractiveSDK];
          });
        }];

    NSMutableDictionary<NSString *, RZPOperationHandler> *handlers = [@{
      RZPSDKVersionsOperation : ^(NSDictionary<NSString *, id> *payload,
                                  RZPSettlement *settlement) {
        (void)payload;
        NSDictionary *versions = @{ @"android" : [NSNull null], @"ios" : RZPiOSSDKVersion };
        NSData *data = [NSJSONSerialization dataWithJSONObject:versions options:0 error:nil];
        NSString *json = [[NSString alloc] initWithData:data encoding:NSUTF8StringEncoding];
        [settlement resolve:json];
      },
    } mutableCopy];
    RZPDiscoveryOperations *discovery = [[RZPDiscoveryOperations alloc]
        initWithSDKOwner:_SDKOwner
                 factory:factory];
    [handlers addEntriesFromDictionary:discovery.handlers];
    RZPOperationTimeoutScheduler defaultTimeoutScheduler = ^dispatch_block_t(
        NSTimeInterval delay,
        dispatch_block_t action) {
      dispatch_block_t timeoutBlock = dispatch_block_create(0, action);
      dispatch_after(dispatch_time(DISPATCH_TIME_NOW, (int64_t)(delay * NSEC_PER_SEC)),
                     dispatch_get_main_queue(),
                     timeoutBlock);
      return ^{
        dispatch_block_cancel(timeoutBlock);
      };
    };
    RZPUPIOperations *UPI = [[RZPUPIOperations alloc]
        initWithSDKOwner:_SDKOwner
        timeoutScheduler:defaultTimeoutScheduler
                 timeout:10.0];
    [handlers addEntriesFromDictionary:UPI.handlers];
    RZPRecommendationOperations *recommendations = [[RZPRecommendationOperations alloc]
        initWithSDKOwner:_SDKOwner
        timeoutScheduler:defaultTimeoutScheduler
                 timeout:10.0];
    [handlers addEntriesFromDictionary:recommendations.handlers];
    RZPSubscriptionOperations *subscriptions = [[RZPSubscriptionOperations alloc]
        initWithSDKOwner:_SDKOwner
        timeoutScheduler:defaultTimeoutScheduler
                 timeout:10.0];
    [handlers addEntriesFromDictionary:subscriptions.handlers];
    RZPAssetOperations *assets = [[RZPAssetOperations alloc] initWithSDKOwner:_SDKOwner];
    [handlers addEntriesFromDictionary:assets.handlers];
    RZPPaymentOperations *payments = [[RZPPaymentOperations alloc]
        initWithSDKOwner:_SDKOwner
        interactiveOperations:_interactiveOperations];
    [handlers addEntriesFromDictionary:payments.handlers];
    _externalPaymentOperations = [[RZPExternalPaymentOperations alloc]
        initWithSDKOwner:_SDKOwner
        interactiveOperations:_interactiveOperations
                 registry:_pluginRegistry];
    [handlers addEntriesFromDictionary:_externalPaymentOperations.handlers];
    _walletOperations = [[RZPWalletOperations alloc]
        initWithSDKOwner:_SDKOwner
        interactiveOperations:_interactiveOperations
                 registry:_pluginRegistry];
    [handlers addEntriesFromDictionary:_walletOperations.handlers];
    _upiTurboOperations = [[RZPUPITurboOperations alloc]
        initWithSDKOwner:_SDKOwner
        interactiveOperations:_interactiveOperations
                 registry:_pluginRegistry
        timeoutScheduler:defaultTimeoutScheduler
                 timeout:10.0];
    [handlers addEntriesFromDictionary:_upiTurboOperations.handlers];
    RZPCardOTPOperations *cardOTP = [[RZPCardOTPOperations alloc]
        initWithSDKOwner:_SDKOwner
        interactiveOperations:_interactiveOperations];
    [handlers addEntriesFromDictionary:cardOTP.handlers];
    _dispatcher = [[RZPOperationDispatcher alloc] initWithHandlers:handlers];

    _notificationCenter = notificationCenter;
    [_notificationCenter addObserver:self
                            selector:@selector(hostWindowDidBecomeHidden:)
                                name:UIWindowDidBecomeHiddenNotification
                              object:nil];
  }
  return self;
}

- (void)invoke:(NSString *)operation
   payloadJson:(NSString *)payloadJson
       resolve:(RCTPromiseResolveBlock)resolve
        reject:(RCTPromiseRejectBlock)reject
{
  RZPExecuteOnMainQueue(^{
    RZPPromiseSettlementTarget *target =
        [[RZPPromiseSettlementTarget alloc] initWithResolve:resolve reject:reject];
    [self.dispatcher dispatchOperation:operation payloadJson:payloadJson target:target];
  });
}

- (void)hostWindowDidBecomeHidden:(NSNotification *)notification
{
  RZPExecuteOnMainQueue(^{
    id object = notification.object;
    if ([object isKindOfClass:[UIWindow class]] &&
        [self.SDKOwner ownsInteractiveHostInWindow:(UIWindow *)object]) {
      [self.interactiveOperations hostDidDisappear];
    }
  });
}

- (void)invalidate
{
  RZPExecuteSynchronouslyOnMainQueue(^{
    if (self.invalidated) {
      return;
    }
    self.invalidated = YES;
    [self.notificationCenter removeObserver:self];
    @try {
      [self.upiTurboOperations invalidate];
      [self.walletOperations invalidate];
      [self.externalPaymentOperations invalidate];
      self.pluginRegistry = nil;
      [self.interactiveOperations invalidate];
    } @finally {
      [self.SDKOwner invalidate];
    }
  });
}

- (void)dealloc
{
  [self.notificationCenter removeObserver:self];
}

- (std::shared_ptr<facebook::react::TurboModule>)getTurboModule:
    (const facebook::react::ObjCTurboModule::InitParams &)params
{
  return std::make_shared<facebook::react::NativeRazorpayCustomUISpecJSI>(params);
}

+ (NSString *)moduleName
{
  return @"RazorpayCustomUI";
}

@end

@implementation RZPPromiseSettlementTarget {
  RCTPromiseResolveBlock _resolve;
  RCTPromiseRejectBlock _reject;
}

- (instancetype)initWithResolve:(RCTPromiseResolveBlock)resolve
                          reject:(RCTPromiseRejectBlock)reject
{
  self = [super init];
  if (self != nil) {
    _resolve = [resolve copy];
    _reject = [reject copy];
  }
  return self;
}

- (void)resolve:(NSString *)value
{
  _resolve(value);
  _resolve = nil;
  _reject = nil;
}

- (void)reject:(RZPNativeError *)error
{
  NSError *nativeError = error.details == nil
      ? nil
      : [NSError errorWithDomain:@"RazorpayCustomUI"
                            code:0
                        userInfo:error.details];
  _reject(error.code, error.message, nativeError);
  _resolve = nil;
  _reject = nil;
}

@end
