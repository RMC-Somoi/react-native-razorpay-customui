#import "RZPSubscriptionOperations.h"
#import "../dispatch/RZPRequestReader.h"

static NSString *const RZPSubscriptionGetAmountOperation = @"subscriptions.getAmount.v1";

static RZPNativeError *RZPSubscriptionsInvalidPayloadError(void)
{
  return [RZPNativeError errorWithCode:@"E_INVALID_ARGUMENT"
                               message:@"The operation payload is invalid."];
}

static RZPNativeError *RZPSubscriptionsSDKFailure(void)
{
  return [RZPNativeError errorWithCode:@"E_SDK"
                               message:@"Razorpay could not return subscription amount."];
}

static void RZPSubscriptionsExecuteOnMain(dispatch_block_t callback)
{
  if (NSThread.isMainThread) {
    callback();
  } else {
    dispatch_async(dispatch_get_main_queue(), callback);
  }
}

static NSString *RZPSubscriptionsSerializeAmount(uint64_t amount)
{
  return [NSString stringWithFormat:@"{\"amount\":\"%llu\"}", amount];
}

@interface RZPSubscriptionTimedOperation : NSObject

- (instancetype)initWithSettlement:(RZPSettlement *)settlement
                                SDK:(id<RZPRazorpaySDK>)SDK
                   timeoutScheduler:(RZPOperationTimeoutScheduler)timeoutScheduler
                            timeout:(NSTimeInterval)timeout;
- (void)resolveAmount:(uint64_t)amount;
- (void)reject:(RZPNativeError *)error;

@end

@interface RZPSubscriptionTimedOperation ()

@property (nonatomic, strong) RZPSettlement *settlement;
@property (nonatomic, strong, nullable) id<RZPRazorpaySDK> SDK;
@property (nonatomic, copy, nullable) dispatch_block_t cancelTimeout;
@property (nonatomic, assign) BOOL finished;

@end

@implementation RZPSubscriptionTimedOperation

- (instancetype)initWithSettlement:(RZPSettlement *)settlement
                                SDK:(id<RZPRazorpaySDK>)SDK
                   timeoutScheduler:(RZPOperationTimeoutScheduler)timeoutScheduler
                            timeout:(NSTimeInterval)timeout
{
  self = [super init];
  if (self != nil) {
    _settlement = settlement;
    _SDK = SDK;
    RZPSubscriptionTimedOperation *operation = self;
    _cancelTimeout = timeoutScheduler(timeout, ^{
      [operation reject:[RZPNativeError errorWithCode:@"E_SDK"
                                               message:@"The Razorpay SDK operation timed out."]];
    });
  }
  return self;
}

- (void)resolveAmount:(uint64_t)amount
{
  NSString *json = RZPSubscriptionsSerializeAmount(amount);
  [self finish:^{
    [self.settlement resolve:json];
  }];
}

- (void)reject:(RZPNativeError *)error
{
  [self finish:^{
    [self.settlement reject:error];
  }];
}

- (void)finish:(dispatch_block_t)settle
{
  NSCAssert(NSThread.isMainThread, @"Subscription settlement must run on the main thread.");
  if (self.finished) {
    return;
  }
  self.finished = YES;
  dispatch_block_t cancelTimeout = self.cancelTimeout;
  self.cancelTimeout = nil;
  cancelTimeout();
  id<RZPRazorpaySDK> SDK = self.SDK;
  self.SDK = nil;
  @try {
    settle();
  } @finally {
    @try {
      [SDK close];
    } @catch (__unused NSException *exception) {
    }
  }
}

@end

@interface RZPSubscriptionOperations ()

@property (nonatomic, strong) RZPRazorpaySDKOwner *SDKOwner;
@property (nonatomic, copy) RZPOperationTimeoutScheduler timeoutScheduler;
@property (nonatomic, assign) NSTimeInterval timeout;

@end

@implementation RZPSubscriptionOperations

- (instancetype)initWithSDKOwner:(RZPRazorpaySDKOwner *)SDKOwner
                timeoutScheduler:(RZPOperationTimeoutScheduler)timeoutScheduler
                          timeout:(NSTimeInterval)timeout
{
  self = [super init];
  if (self != nil) {
    _SDKOwner = SDKOwner;
    _timeoutScheduler = [timeoutScheduler copy];
    _timeout = timeout;
  }
  return self;
}

- (NSDictionary<NSString *, RZPOperationHandler> *)handlers
{
  RZPSubscriptionOperations *operations = self;
  return @{
    RZPSubscriptionGetAmountOperation : ^(NSDictionary<NSString *, id> *payload,
                                          RZPSettlement *settlement) {
      [operations getAmount:payload settlement:settlement];
    },
  };
}

- (void)getAmount:(NSDictionary<NSString *, id> *)payload settlement:(RZPSettlement *)settlement
{
  NSString *keyID = RZPRequestRequiredNonBlankString(payload, @"keyId");
  NSString *subscriptionID = RZPRequestRequiredNonBlankString(payload, @"subscriptionId");
  NSDictionary<NSString *, id> *options = nil;
  BOOL validOptions = RZPRequestReadOptionalDictionary(payload, @"options", &options);
  BOOL hasOptions = options != nil;
  if (keyID == nil || !validOptions || ((subscriptionID == nil) == !hasOptions)) {
    [settlement reject:RZPSubscriptionsInvalidPayloadError()];
    return;
  }

  RZPNativeError *acquisitionError = nil;
  id<RZPRazorpaySDK> SDK = [self.SDKOwner acquireNonInteractiveSDKWithKeyID:keyID
                                                                      error:&acquisitionError];
  if (SDK == nil) {
    [settlement reject:acquisitionError ?: RZPSubscriptionsSDKFailure()];
    return;
  }

  RZPSubscriptionTimedOperation *operation = [[RZPSubscriptionTimedOperation alloc]
      initWithSettlement:settlement
                     SDK:SDK
        timeoutScheduler:self.timeoutScheduler
                 timeout:self.timeout];
  void (^success)(uint64_t) = ^(uint64_t amount) {
    RZPSubscriptionsExecuteOnMain(^{
      [operation resolveAmount:amount];
    });
  };
  dispatch_block_t failure = ^{
    RZPSubscriptionsExecuteOnMain(^{
      [operation reject:RZPSubscriptionsSDKFailure()];
    });
  };
  @try {
    if (subscriptionID != nil) {
      [SDK getSubscriptionAmountWithSubscriptionID:subscriptionID
                                          success:success
                                          failure:failure];
    } else {
      [SDK getSubscriptionAmountWithOptions:options success:success failure:failure];
    }
  } @catch (__unused NSException *exception) {
    [operation reject:RZPSubscriptionsSDKFailure()];
  }
}

@end
