#import <Foundation/Foundation.h>

#import "../../dispatch/RZPOperationDispatcher.h"
#import "../../lifecycle/RZPInteractiveOperationCoordinator.h"
#import "../../lifecycle/RZPRazorpaySDKOwner.h"

NS_ASSUME_NONNULL_BEGIN

@interface RZPCardOTPOperations : NSObject

- (instancetype)initWithSDKOwner:(RZPRazorpaySDKOwner *)SDKOwner
            interactiveOperations:(RZPInteractiveOperationCoordinator *)interactiveOperations;

@property (nonatomic, copy, readonly) NSDictionary<NSString *, RZPOperationHandler> *handlers;

@end

NS_ASSUME_NONNULL_END
