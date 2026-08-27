#import <Foundation/Foundation.h>

#import "../dispatch/RZPOperationDispatcher.h"
#import "../lifecycle/RZPInteractiveOperationCoordinator.h"
#import "../lifecycle/RZPRazorpaySDKOwner.h"

NS_ASSUME_NONNULL_BEGIN

@interface RZPPaymentOperations : NSObject

- (instancetype)initWithSDKOwner:(RZPRazorpaySDKOwner *)SDKOwner
            interactiveOperations:(RZPInteractiveOperationCoordinator *)interactiveOperations
    NS_DESIGNATED_INITIALIZER;
- (instancetype)init NS_UNAVAILABLE;

@property (nonatomic, copy, readonly) NSDictionary<NSString *, RZPOperationHandler> *handlers;

@end

NS_ASSUME_NONNULL_END
