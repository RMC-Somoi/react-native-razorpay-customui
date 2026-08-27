#import "RZPRecommendationOperations.h"
#import "../dispatch/RZPRequestReader.h"

static NSString *const RZPRecommendationsGetOperation = @"recommendations.get.v1";

static RZPNativeError *RZPRecommendationsInvalidPayloadError(void)
{
  return [RZPNativeError errorWithCode:@"E_INVALID_ARGUMENT"
                               message:@"The operation payload is invalid."];
}

static RZPNativeError *RZPRecommendationsSDKFailure(void)
{
  return [RZPNativeError errorWithCode:@"E_SDK"
                               message:@"Razorpay could not return recommendations."];
}

static NSString *_Nullable RZPRecommendationsSerialize(id value)
{
  if (![NSJSONSerialization isValidJSONObject:value]) {
    return nil;
  }
  NSError *error = nil;
  NSData *data = [NSJSONSerialization dataWithJSONObject:value options:0 error:&error];
  if (data == nil || error != nil) {
    return nil;
  }
  return [[NSString alloc] initWithData:data encoding:NSUTF8StringEncoding];
}

static void RZPRecommendationsExecuteOnMain(dispatch_block_t callback)
{
  if (NSThread.isMainThread) {
    callback();
  } else {
    dispatch_async(dispatch_get_main_queue(), callback);
  }
}

@interface RZPRecommendationsTimedOperation : NSObject

- (instancetype)initWithSettlement:(RZPSettlement *)settlement
                                SDK:(id<RZPRazorpaySDK>)SDK
                   timeoutScheduler:(RZPOperationTimeoutScheduler)timeoutScheduler
                            timeout:(NSTimeInterval)timeout;
- (void)resolve:(NSString *)json;
- (void)reject:(RZPNativeError *)error;

@end

@interface RZPRecommendationsTimedOperation ()

@property (nonatomic, strong) RZPSettlement *settlement;
@property (nonatomic, strong, nullable) id<RZPRazorpaySDK> SDK;
@property (nonatomic, copy, nullable) dispatch_block_t cancelTimeout;
@property (nonatomic, assign) BOOL finished;

@end

@implementation RZPRecommendationsTimedOperation

- (instancetype)initWithSettlement:(RZPSettlement *)settlement
                                SDK:(id<RZPRazorpaySDK>)SDK
                   timeoutScheduler:(RZPOperationTimeoutScheduler)timeoutScheduler
                            timeout:(NSTimeInterval)timeout
{
  self = [super init];
  if (self != nil) {
    _settlement = settlement;
    _SDK = SDK;
    RZPRecommendationsTimedOperation *operation = self;
    _cancelTimeout = timeoutScheduler(timeout, ^{
      [operation reject:[RZPNativeError errorWithCode:@"E_SDK"
                                               message:@"The Razorpay SDK operation timed out."]];
    });
  }
  return self;
}

- (void)resolve:(NSString *)json
{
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
  NSCAssert(NSThread.isMainThread, @"Recommendation settlement must run on the main thread.");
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

@interface RZPRecommendationOperations ()

@property (nonatomic, strong) RZPRazorpaySDKOwner *SDKOwner;
@property (nonatomic, copy) RZPOperationTimeoutScheduler timeoutScheduler;
@property (nonatomic, assign) NSTimeInterval timeout;

@end

@implementation RZPRecommendationOperations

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
  RZPRecommendationOperations *operations = self;
  return @{
    RZPRecommendationsGetOperation : ^(NSDictionary<NSString *, id> *payload,
                                       RZPSettlement *settlement) {
      [operations getRecommendations:payload settlement:settlement];
    },
  };
}

- (void)getRecommendations:(NSDictionary<NSString *, id> *)payload
                settlement:(RZPSettlement *)settlement
{
  NSString *keyID = RZPRequestRequiredNonBlankString(payload, @"keyId");
  NSDictionary<NSString *, id> *options = RZPRequestRequiredDictionary(payload, @"options");
  if (keyID == nil || options == nil) {
    [settlement reject:RZPRecommendationsInvalidPayloadError()];
    return;
  }

  RZPNativeError *acquisitionError = nil;
  id<RZPRazorpaySDK> SDK = [self.SDKOwner acquireNonInteractiveSDKWithKeyID:keyID
                                                                      error:&acquisitionError];
  if (SDK == nil) {
    [settlement reject:acquisitionError ?: RZPRecommendationsSDKFailure()];
    return;
  }

  RZPRecommendationsTimedOperation *operation = [[RZPRecommendationsTimedOperation alloc]
      initWithSettlement:settlement
                     SDK:SDK
        timeoutScheduler:self.timeoutScheduler
                 timeout:self.timeout];
  @try {
    [SDK getRecommendedInstrumentsWithOptions:options
                                      success:^(NSDictionary<NSString *, id> *recommendations) {
                                        RZPRecommendationsExecuteOnMain(^{
                                          NSString *json = RZPRecommendationsSerialize(@{
                                            @"data" : recommendations ?: @{},
                                          });
                                          if (json == nil) {
                                            [operation reject:RZPRecommendationsSDKFailure()];
                                          } else {
                                            [operation resolve:json];
                                          }
                                        });
                                      }
                                      failure:^{
                                        RZPRecommendationsExecuteOnMain(^{
                                          [operation reject:RZPRecommendationsSDKFailure()];
                                        });
                                      }];
  } @catch (__unused NSException *exception) {
    [operation reject:RZPRecommendationsSDKFailure()];
  }
}

@end
