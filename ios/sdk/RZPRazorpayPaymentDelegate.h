#import <Foundation/Foundation.h>

NS_ASSUME_NONNULL_BEGIN

@protocol RZPRazorpayPaymentCallbackTarget <NSObject>

- (void)paymentDidSucceedWithID:(nullable id)paymentID
                           data:(nullable id)data;
- (void)paymentDidFailWithCode:(int32_t)code
                   description:(nullable id)description
                          data:(nullable id)data;

@end


@interface RZPRazorpayPaymentDelegate : NSObject

- (instancetype)initWithTarget:(id<RZPRazorpayPaymentCallbackTarget>)target
    NS_DESIGNATED_INITIALIZER;
- (instancetype)init NS_UNAVAILABLE;

@end

NS_ASSUME_NONNULL_END
