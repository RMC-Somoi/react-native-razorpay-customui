#import "RZPDiscoveryOperations.h"
#import "../dispatch/RZPRequestReader.h"

static NSString *const RZPPaymentMethodsOperation = @"paymentMethods.get.v1";
static NSString *const RZPUPIAppsOperation = @"upi.getApps.v1";
static NSString *const RZPCardValidationOperation = @"cards.validate.v1";
static NSTimeInterval const RZPDefaultOperationTimeout = 10.0;

static RZPNativeError *RZPInvalidPayloadError(void)
{
  return [RZPNativeError errorWithCode:@"E_INVALID_ARGUMENT"
                               message:@"The operation payload is invalid."];
}

static RZPNativeError *RZPSDKFailure(NSString *capability)
{
  return [RZPNativeError errorWithCode:@"E_SDK"
                               message:[NSString stringWithFormat:@"Razorpay could not return %@.",
                                                                  capability]];
}

static NSString *_Nullable RZPSerializeJSONObject(id value)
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

static void RZPExecuteDiscoveryCallbackOnMain(dispatch_block_t callback)
{
  if (NSThread.isMainThread) {
    callback();
  } else {
    dispatch_async(dispatch_get_main_queue(), callback);
  }
}

@interface RZPTimedNonInteractiveOperation : NSObject

- (instancetype)initWithSettlement:(RZPSettlement *)settlement
                                SDK:(nullable id<RZPRazorpaySDK>)SDK
                   timeoutScheduler:(RZPOperationTimeoutScheduler)timeoutScheduler
                            timeout:(NSTimeInterval)timeout;
- (void)resolve:(NSString *)json;
- (void)reject:(RZPNativeError *)error;

@end

@interface RZPTimedNonInteractiveOperation ()

@property (nonatomic, strong) RZPSettlement *settlement;
@property (nonatomic, strong, nullable) id<RZPRazorpaySDK> SDK;
@property (nonatomic, copy, nullable) dispatch_block_t cancelTimeout;
@property (nonatomic, assign) BOOL finished;

@end


@implementation RZPTimedNonInteractiveOperation

- (instancetype)initWithSettlement:(RZPSettlement *)settlement
                                SDK:(id<RZPRazorpaySDK>)SDK
                   timeoutScheduler:(RZPOperationTimeoutScheduler)timeoutScheduler
                            timeout:(NSTimeInterval)timeout
{
  self = [super init];
  if (self != nil) {
    _settlement = settlement;
    _SDK = SDK;
    RZPTimedNonInteractiveOperation *operation = self;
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
  NSCAssert(NSThread.isMainThread, @"Discovery settlement must run on the main thread.");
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
      // The settlement and owned reference still complete when close throws.
    }
  }
}

@end


@interface RZPDiscoveryOperations ()

@property (nonatomic, strong) RZPRazorpaySDKOwner *SDKOwner;
@property (nonatomic, strong) id<RZPRazorpaySDKFactory> factory;
@property (nonatomic, copy) RZPOperationTimeoutScheduler timeoutScheduler;
@property (nonatomic, assign) NSTimeInterval timeout;

@end


@implementation RZPDiscoveryOperations

- (instancetype)initWithSDKOwner:(RZPRazorpaySDKOwner *)SDKOwner
                          factory:(id<RZPRazorpaySDKFactory>)factory
{
  return [self initWithSDKOwner:SDKOwner
                        factory:factory
               timeoutScheduler:^dispatch_block_t(NSTimeInterval delay,
                                                   dispatch_block_t action) {
                 dispatch_block_t timeoutBlock = dispatch_block_create(0, action);
                 dispatch_after(dispatch_time(DISPATCH_TIME_NOW,
                                              (int64_t)(delay * NSEC_PER_SEC)),
                                dispatch_get_main_queue(),
                                timeoutBlock);
                 return ^{
                   dispatch_block_cancel(timeoutBlock);
                 };
               }
                        timeout:RZPDefaultOperationTimeout];
}

- (instancetype)initWithSDKOwner:(RZPRazorpaySDKOwner *)SDKOwner
                          factory:(id<RZPRazorpaySDKFactory>)factory
                 timeoutScheduler:(RZPOperationTimeoutScheduler)timeoutScheduler
                          timeout:(NSTimeInterval)timeout
{
  self = [super init];
  if (self != nil) {
    _SDKOwner = SDKOwner;
    _factory = factory;
    _timeoutScheduler = [timeoutScheduler copy];
    _timeout = timeout;
  }
  return self;
}

- (NSDictionary<NSString *, RZPOperationHandler> *)handlers
{
  RZPDiscoveryOperations *operations = self;
  return @{
    RZPPaymentMethodsOperation : ^(NSDictionary<NSString *, id> *payload,
                                   RZPSettlement *settlement) {
      [operations getPaymentMethods:payload settlement:settlement];
    },
    RZPUPIAppsOperation : ^(NSDictionary<NSString *, id> *payload,
                            RZPSettlement *settlement) {
      [operations getUPIApps:payload settlement:settlement];
    },
    RZPCardValidationOperation : ^(NSDictionary<NSString *, id> *payload,
                                   RZPSettlement *settlement) {
      [operations validateCard:payload settlement:settlement];
    },
  };
}

- (void)getPaymentMethods:(NSDictionary<NSString *, id> *)payload
                settlement:(RZPSettlement *)settlement
{
  NSString *keyID = RZPRequestRequiredNonBlankString(payload, @"keyId");
  if (keyID == nil) {
    [settlement reject:RZPInvalidPayloadError()];
    return;
  }
  RZPNativeError *acquisitionError = nil;
  id<RZPRazorpaySDK> SDK = [self.SDKOwner acquireNonInteractiveSDKWithKeyID:keyID
                                                                      error:&acquisitionError];
  if (SDK == nil) {
    [settlement reject:acquisitionError ?: RZPSDKFailure(@"payment methods")];
    return;
  }

  NSMutableDictionary<NSString *, id> *options = [payload mutableCopy];
  [options removeObjectForKey:@"keyId"];
  RZPTimedNonInteractiveOperation *operation = [[RZPTimedNonInteractiveOperation alloc]
      initWithSettlement:settlement
                     SDK:SDK
        timeoutScheduler:self.timeoutScheduler
                 timeout:self.timeout];
  @try {
    [SDK getPaymentMethodsWithOptions:options.count == 0 ? nil : options
                              success:^(NSDictionary<NSString *, id> *methods) {
                                RZPExecuteDiscoveryCallbackOnMain(^{
                                  NSString *json = RZPSerializeJSONObject(methods);
                                  if (json == nil) {
                                    [operation reject:RZPSDKFailure(@"payment methods")];
                                  } else {
                                    [operation resolve:json];
                                  }
                                });
                              }
                              failure:^{
                                RZPExecuteDiscoveryCallbackOnMain(^{
                                  [operation reject:RZPSDKFailure(@"payment methods")];
                                });
                              }];
  } @catch (__unused NSException *exception) {
    [operation reject:RZPSDKFailure(@"payment methods")];
  }
}

- (void)getUPIApps:(NSDictionary<NSString *, id> *)payload
         settlement:(RZPSettlement *)settlement
{
  if (RZPRequestRequiredNonBlankString(payload, @"keyId") == nil) {
    [settlement reject:RZPInvalidPayloadError()];
    return;
  }
  id recurringValue = payload[@"recurring"];
  if (recurringValue != nil &&
      (![recurringValue isKindOfClass:[NSNumber class]] ||
       CFGetTypeID((__bridge CFTypeRef)recurringValue) != CFBooleanGetTypeID())) {
    [settlement reject:RZPInvalidPayloadError()];
    return;
  }
  BOOL recurring = [recurringValue boolValue];
  RZPTimedNonInteractiveOperation *operation = [[RZPTimedNonInteractiveOperation alloc]
      initWithSettlement:settlement
                     SDK:nil
        timeoutScheduler:self.timeoutScheduler
                 timeout:self.timeout];
  @try {
    [self.factory getUPIAppsRecurring:recurring
                              handler:^(NSArray<NSDictionary<NSString *, id> *> *apps) {
                                RZPExecuteDiscoveryCallbackOnMain(^{
                                  NSString *json = RZPSerializeJSONObject(apps);
                                  if (json == nil) {
                                    [operation reject:RZPSDKFailure(@"UPI app discovery")];
                                  } else {
                                    [operation resolve:json];
                                  }
                                });
                              }];
  } @catch (__unused NSException *exception) {
    [operation reject:RZPSDKFailure(@"UPI app discovery")];
  }
}

- (void)validateCard:(NSDictionary<NSString *, id> *)payload
           settlement:(RZPSettlement *)settlement
{
  NSString *keyID = RZPRequestRequiredNonBlankString(payload, @"keyId");
  NSString *cardNumber = RZPRequestRequiredNonBlankString(payload, @"cardNumber");
  if (keyID == nil || cardNumber == nil) {
    [settlement reject:RZPInvalidPayloadError()];
    return;
  }
  RZPNativeError *acquisitionError = nil;
  id<RZPRazorpaySDK> SDK = [self.SDKOwner acquireNonInteractiveSDKWithKeyID:keyID
                                                                      error:&acquisitionError];
  if (SDK == nil) {
    [settlement reject:acquisitionError ?: RZPSDKFailure(@"card validation")];
    return;
  }
  @try {
    BOOL valid = [SDK isCardValid:cardNumber];
    NSString *network = [SDK cardNetworkForNumber:cardNumber];
    NSMutableDictionary<NSString *, id> *result = [@{ @"isValid" : @(valid) } mutableCopy];
    if (network.length > 0) {
      result[@"network"] = network;
      NSInteger expectedLength = [SDK cardNetworkLength:network];
      if (expectedLength > 0) {
        result[@"expectedLength"] = @(expectedLength);
      }
    }
    NSString *json = RZPSerializeJSONObject(result);
    if (json == nil) {
      [settlement reject:RZPSDKFailure(@"card validation")];
    } else {
      [settlement resolve:json];
    }
  } @catch (__unused NSException *exception) {
    [settlement reject:RZPSDKFailure(@"card validation")];
  } @finally {
    @try {
      [SDK close];
    } @catch (__unused NSException *exception) {
      // The operation has already settled and the reference is not retained.
    }
  }
}

@end
