#import "RZPSettlement.h"

@implementation RZPNativeError

+ (instancetype)errorWithCode:(NSString *)code message:(NSString *)message
{
  return [self errorWithCode:code message:message details:nil];
}

+ (instancetype)errorWithCode:(NSString *)code
                       message:(NSString *)message
                       details:(NSDictionary<NSString *, id> *)details
{
  RZPNativeError *error = [RZPNativeError new];
  error->_code = [code copy];
  error->_message = [message copy];
  error->_details = [details copy];
  return error;
}

@end

@interface RZPSettlement ()

@property (nonatomic, strong, nullable) id<RZPSettlementTarget> target;
@property (nonatomic, copy, nullable) dispatch_block_t onSettled;
@property (nonatomic, strong) NSLock *lock;
@property (nonatomic, assign) BOOL settled;

@end

@implementation RZPSettlement

+ (instancetype)onceWithTarget:(id<RZPSettlementTarget>)target
{
  RZPSettlement *settlement = [RZPSettlement new];
  settlement.target = target;
  settlement.lock = [NSLock new];
  return settlement;
}

- (BOOL)registerOnSettled:(dispatch_block_t)onSettled
{
  [self.lock lock];
  if (self.settled || self.onSettled != nil) {
    [self.lock unlock];
    return NO;
  }
  self.onSettled = [onSettled copy];
  [self.lock unlock];
  return YES;
}

- (void)resolve:(NSString *)value
{
  [self settleTarget:^(id<RZPSettlementTarget> target) {
    [target resolve:value];
  }];
}

- (void)reject:(RZPNativeError *)error
{
  [self settleTarget:^(id<RZPSettlementTarget> target) {
    [target reject:error];
  }];
}

- (void)settleTarget:(void (^)(id<RZPSettlementTarget> target))callback
{
  [self.lock lock];
  if (self.settled) {
    [self.lock unlock];
    return;
  }
  self.settled = YES;
  id<RZPSettlementTarget> target = self.target;
  dispatch_block_t onSettled = self.onSettled;
  self.target = nil;
  self.onSettled = nil;
  [self.lock unlock];

  @try {
    callback(target);
  } @finally {
    if (onSettled != nil) {
      onSettled();
    }
  }
}

@end
