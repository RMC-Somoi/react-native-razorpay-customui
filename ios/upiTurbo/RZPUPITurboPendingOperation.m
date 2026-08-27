#import "RZPUPITurboPendingOperation.h"

@interface RZPUPITurboPendingOperation ()
@property (nonatomic, copy, nullable) dispatch_block_t timeoutCancellation;
@end

@implementation RZPUPITurboPendingOperation

- (instancetype)initWithSettlement:(RZPSettlement *)settlement
                           adapter:(id<RZPUPITurboAdapter>)adapter
            initializedAfterSuccess:(NSNumber *)initializedAfterSuccess
{
  self = [super init];
  if (self != nil) {
    _settlement = settlement;
    _adapter = adapter;
    _initializedAfterSuccess = initializedAfterSuccess;
  }
  return self;
}

- (void)installTimeoutCancellation:(dispatch_block_t)cancelTimeout
{
  self.timeoutCancellation = cancelTimeout;
}

- (void)cancelTimeout
{
  dispatch_block_t cancelTimeout = self.timeoutCancellation;
  self.timeoutCancellation = nil;
  if (cancelTimeout != nil) {
    cancelTimeout();
  }
}

@end
