#import <Foundation/Foundation.h>

#import "../dispatch/RZPOperationDispatcher.h"
#import "../lifecycle/RZPInteractiveOperationCoordinator.h"
#import "../lifecycle/RZPOperationTimeout.h"
#import "../lifecycle/RZPRazorpaySDKOwner.h"
#import "../plugins/RZPNativePluginRegistry.h"

NS_ASSUME_NONNULL_BEGIN

@interface RZPUPITurboOperations : NSObject

- (instancetype)initWithSDKOwner:(RZPRazorpaySDKOwner *)SDKOwner
           interactiveOperations:(RZPInteractiveOperationCoordinator *)interactiveOperations
                         registry:(RZPNativePluginRegistry *)registry
                timeoutScheduler:(RZPOperationTimeoutScheduler)timeoutScheduler
                          timeout:(NSTimeInterval)timeout NS_DESIGNATED_INITIALIZER;
- (instancetype)init NS_UNAVAILABLE;

- (NSDictionary<NSString *, RZPOperationHandler> *)handlers;
- (void)invalidate;

@end

NS_ASSUME_NONNULL_END
