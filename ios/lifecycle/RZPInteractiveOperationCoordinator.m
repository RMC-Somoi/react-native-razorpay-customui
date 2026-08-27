#import "RZPInteractiveOperationCoordinator.h"

@interface RZPInteractiveOperationCoordinator ()

@property (nonatomic, copy, nullable) dispatch_block_t terminalCleanup;
@property (nonatomic, strong) NSLock *lock;
@property (nonatomic, strong, nullable) RZPSettlement *activeSettlement;
@property (nonatomic, assign) BOOL cleanupInProgress;
@property (nonatomic, assign) BOOL invalidated;

@end

@implementation RZPInteractiveOperationCoordinator

- (instancetype)initWithTerminalCleanup:(dispatch_block_t)terminalCleanup
{
  self = [super init];
  if (self != nil) {
    _terminalCleanup = [terminalCleanup copy];
    _lock = [NSLock new];
  }
  return self;
}

- (BOOL)hasActiveOperation
{
  [self.lock lock];
  BOOL active = self.activeSettlement != nil || self.cleanupInProgress;
  [self.lock unlock];
  return active;
}

- (BOOL)claimSettlement:(RZPSettlement *)settlement
{
  [self.lock lock];
  RZPNativeError *rejection = nil;
  if (self.invalidated) {
    rejection = [self bridgeUnavailableError];
  } else if (self.activeSettlement != nil || self.cleanupInProgress) {
    rejection = [RZPNativeError errorWithCode:@"E_BUSY"
                                      message:@"Another interactive payment is already active."];
  }

  if (rejection != nil) {
    [self.lock unlock];
    [settlement reject:rejection];
    return NO;
  }

  __weak RZPInteractiveOperationCoordinator *weakSelf = self;
  __weak RZPSettlement *weakSettlement = settlement;
  if (![settlement registerOnSettled:^{
        [weakSelf finishSettlement:weakSettlement];
      }]) {
    [self.lock unlock];
    return NO;
  }
  self.activeSettlement = settlement;
  [self.lock unlock];
  return YES;
}

- (void)hostDidDisappear
{
  RZPSettlement *pending = [self detachActiveSettlement];
  [self performTerminalCleanupIfNeeded:pending != nil];
  [pending reject:[RZPNativeError errorWithCode:@"E_UNAVAILABLE"
                                        message:@"The host iOS view controller is no longer available."]];
}

- (void)invalidate
{
  [self.lock lock];
  self.invalidated = YES;
  [self.lock unlock];

  RZPSettlement *pending = [self detachActiveSettlement];
  [self performTerminalCleanupIfNeeded:pending != nil];
  [pending reject:[self bridgeUnavailableError]];
}

- (void)finishSettlement:(RZPSettlement *)settlement
{
  [self.lock lock];
  BOOL ownsSettlement = self.activeSettlement == settlement;
  if (ownsSettlement) {
    self.activeSettlement = nil;
    self.cleanupInProgress = YES;
  }
  [self.lock unlock];

  [self performTerminalCleanupIfNeeded:ownsSettlement];
}

- (RZPSettlement *)detachActiveSettlement
{
  [self.lock lock];
  RZPSettlement *pending = self.activeSettlement;
  if (pending != nil) {
    self.activeSettlement = nil;
    self.cleanupInProgress = YES;
  }
  [self.lock unlock];
  return pending;
}

- (void)performTerminalCleanupIfNeeded:(BOOL)shouldCleanUp
{
  if (!shouldCleanUp) {
    return;
  }

  @try {
    if (self.terminalCleanup != nil) {
      self.terminalCleanup();
    }
  } @catch (__unused NSException *exception) {
    // Teardown is best effort and must never prevent settlement or invalidation.
  } @finally {
    [self.lock lock];
    self.cleanupInProgress = NO;
    [self.lock unlock];
  }
}

- (RZPNativeError *)bridgeUnavailableError
{
  return [RZPNativeError errorWithCode:@"E_UNAVAILABLE"
                               message:@"The React Native bridge is no longer available."];
}

@end
