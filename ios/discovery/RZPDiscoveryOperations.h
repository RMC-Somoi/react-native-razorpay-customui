#import <Foundation/Foundation.h>

#import "../dispatch/RZPOperationDispatcher.h"
#import "../lifecycle/RZPOperationTimeout.h"
#import "../lifecycle/RZPRazorpaySDKOwner.h"

NS_ASSUME_NONNULL_BEGIN

@interface RZPDiscoveryOperations : NSObject

- (instancetype)initWithSDKOwner:(RZPRazorpaySDKOwner *)SDKOwner
                          factory:(id<RZPRazorpaySDKFactory>)factory;
- (instancetype)initWithSDKOwner:(RZPRazorpaySDKOwner *)SDKOwner
                          factory:(id<RZPRazorpaySDKFactory>)factory
                 timeoutScheduler:(RZPOperationTimeoutScheduler)timeoutScheduler
                          timeout:(NSTimeInterval)timeout NS_DESIGNATED_INITIALIZER;
- (instancetype)init NS_UNAVAILABLE;

- (NSDictionary<NSString *, RZPOperationHandler> *)handlers;

@end

NS_ASSUME_NONNULL_END
