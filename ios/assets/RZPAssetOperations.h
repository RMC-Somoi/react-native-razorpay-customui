#import <Foundation/Foundation.h>

#import "../dispatch/RZPOperationDispatcher.h"
#import "../lifecycle/RZPRazorpaySDKOwner.h"

NS_ASSUME_NONNULL_BEGIN

@interface RZPAssetOperations : NSObject

- (instancetype)initWithSDKOwner:(RZPRazorpaySDKOwner *)SDKOwner NS_DESIGNATED_INITIALIZER;
- (instancetype)init NS_UNAVAILABLE;

- (NSDictionary<NSString *, RZPOperationHandler> *)handlers;

@end

NS_ASSUME_NONNULL_END
