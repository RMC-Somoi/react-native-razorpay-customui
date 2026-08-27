#import "RZPUPIOperations.h"
#import "../dispatch/RZPRequestReader.h"

static NSString *const RZPValidateVPAOperation = @"upi.validateVpa.v1";

static RZPNativeError *RZPUPIInvalidPayloadError(void)
{
  return [RZPNativeError errorWithCode:@"E_INVALID_ARGUMENT"
                               message:@"The operation payload is invalid."];
}

static RZPNativeError *RZPUPISDKFailure(NSString *capability)
{
  return [RZPNativeError errorWithCode:@"E_SDK"
                               message:[NSString stringWithFormat:@"Razorpay could not return %@.",
                                                                  capability]];
}

static NSString *_Nullable RZPUPISerializeJSONObject(id value)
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

static void RZPUPIExecuteOnMain(dispatch_block_t callback)
{
  if (NSThread.isMainThread) {
    callback();
  } else {
    dispatch_async(dispatch_get_main_queue(), callback);
  }
}

@interface RZPUPITimedOperation : NSObject

- (instancetype)initWithSettlement:(RZPSettlement *)settlement
                                SDK:(id<RZPRazorpaySDK>)SDK
                   timeoutScheduler:(RZPOperationTimeoutScheduler)timeoutScheduler
                            timeout:(NSTimeInterval)timeout;
- (void)resolve:(NSString *)json;
- (void)reject:(RZPNativeError *)error;

@end

@interface RZPUPITimedOperation ()

@property (nonatomic, strong) RZPSettlement *settlement;
@property (nonatomic, strong, nullable) id<RZPRazorpaySDK> SDK;
@property (nonatomic, copy, nullable) dispatch_block_t cancelTimeout;
@property (nonatomic, assign) BOOL finished;

@end

@implementation RZPUPITimedOperation

- (instancetype)initWithSettlement:(RZPSettlement *)settlement
                                SDK:(id<RZPRazorpaySDK>)SDK
                   timeoutScheduler:(RZPOperationTimeoutScheduler)timeoutScheduler
                            timeout:(NSTimeInterval)timeout
{
  self = [super init];
  if (self != nil) {
    _settlement = settlement;
    _SDK = SDK;
    RZPUPITimedOperation *operation = self;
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
  NSCAssert(NSThread.isMainThread, @"UPI settlement must run on the main thread.");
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

@interface RZPUPIOperations ()

@property (nonatomic, strong) RZPRazorpaySDKOwner *SDKOwner;
@property (nonatomic, copy) RZPOperationTimeoutScheduler timeoutScheduler;
@property (nonatomic, assign) NSTimeInterval timeout;

@end

@implementation RZPUPIOperations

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
  RZPUPIOperations *operations = self;
  return @{
    RZPValidateVPAOperation : ^(NSDictionary<NSString *, id> *payload,
                                RZPSettlement *settlement) {
      [operations validateVPA:payload settlement:settlement];
    },
  };
}

- (void)validateVPA:(NSDictionary<NSString *, id> *)payload settlement:(RZPSettlement *)settlement
{
  NSString *keyID = RZPRequestRequiredNonBlankString(payload, @"keyId");
  NSString *VPA = RZPRequestRequiredNonBlankString(payload, @"vpa");
  if (keyID == nil || VPA == nil) {
    [settlement reject:RZPUPIInvalidPayloadError()];
    return;
  }

  RZPNativeError *acquisitionError = nil;
  id<RZPRazorpaySDK> SDK = [self.SDKOwner acquireNonInteractiveSDKWithKeyID:keyID
                                                                      error:&acquisitionError];
  if (SDK == nil) {
    [settlement reject:acquisitionError ?: RZPUPISDKFailure(@"VPA validation")];
    return;
  }

  RZPUPITimedOperation *operation = [[RZPUPITimedOperation alloc]
      initWithSettlement:settlement
                     SDK:SDK
        timeoutScheduler:self.timeoutScheduler
                 timeout:self.timeout];
  @try {
    [SDK validateVPA:VPA
             success:^(NSDictionary<NSString *, id> *data) {
               RZPUPIExecuteOnMain(^{
                 [self finishVPAOperation:operation isValid:YES data:data];
               });
             }
             failure:^(NSDictionary<NSString *, id> *data) {
               RZPUPIExecuteOnMain(^{
                 [self finishVPAOperation:operation isValid:NO data:data];
               });
             }];
  } @catch (__unused NSException *exception) {
    [operation reject:RZPUPISDKFailure(@"VPA validation")];
  }
}

- (void)finishVPAOperation:(RZPUPITimedOperation *)operation
                   isValid:(BOOL)isValid
                      data:(NSDictionary<NSString *, id> *)data
{
  NSDictionary *envelope = @{
    @"isValid" : @(isValid),
    @"data" : data ?: @{},
  };
  NSString *json = RZPUPISerializeJSONObject(envelope);
  if (json == nil) {
    [operation reject:RZPUPISDKFailure(@"VPA validation")];
  } else {
    [operation resolve:json];
  }
}

@end
